"""
Endpoints called by the smart glasses themselves (not the parent app).

The glasses identify themselves with the code printed on them (the same code the
parent scans to pair them). If DEVICE_API_KEY is set in .env, every request must
also send it in the X-Device-Key header.
"""
import base64
import binascii
import json
import logging
import os
import secrets
import uuid
from datetime import datetime, timedelta, timezone
from pathlib import Path

from fastapi import APIRouter, Depends, File, Form, Header, HTTPException, UploadFile
from sqlalchemy.orm import Session, object_session

from app import emergency, inbox, schemas, walking, whereabouts
from app.database import get_db
from app.models import EmergencyAlert, PersonDevice, PlannedTrip, TripPoint
from app.deps import _aware, apply_trip_status, record_trip_point, track_trip

router = APIRouter(prefix="/api/devices", tags=["devices (glasses)"])

UPLOAD_DIR = Path(__file__).resolve().parent.parent.parent / "uploads"
log = logging.getLogger("uvicorn.error")

MAX_IMAGE_BYTES = 5 * 1024 * 1024
NORMAL_VOLUME = 60
MAX_FRAMES = 20       # per burst
FRAME_MS = 200        # 5 pictures a second
OLD_FIX = timedelta(minutes=5)     # an alert says how old its position is after this


def paired_device(
    device_code: str,
    x_device_key: str | None = Header(None),
    db: Session = Depends(get_db),
) -> PersonDevice:
    expected = os.getenv("DEVICE_API_KEY")
    if expected and not secrets.compare_digest((x_device_key or "").encode(), expected.encode()):
        log.warning("Refused the glasses %.20r: wrong or missing key (DEVICE_KEY in their config.h)", device_code)
        raise HTTPException(status_code=401, detail="Wrong glasses key. DEVICE_KEY in config.h must be the same as "
                                                    "DEVICE_API_KEY in AI/.env")
    device = db.query(PersonDevice).filter(PersonDevice.device_code == device_code.strip().upper()).first()
    if device is None:
        raise HTTPException(status_code=404, detail="These glasses are not paired yet")
    return device


def _save_image(data_b64: str) -> str:
    try:
        raw = base64.b64decode(data_b64.split(",")[-1], validate=True)
    except (binascii.Error, ValueError):
        raise HTTPException(status_code=422, detail="image_base64 is not valid base64")
    if len(raw) > MAX_IMAGE_BYTES:
        raise HTTPException(status_code=413, detail="Image is larger than 5 MB")
    return _store(raw)


def _store(raw: bytes) -> str:
    ext = ".png" if raw[:8] == b"\x89PNG\r\n\x1a\n" else ".jpg"
    folder = UPLOAD_DIR / "alerts"
    folder.mkdir(parents=True, exist_ok=True)
    name = f"{uuid.uuid4().hex}{ext}"
    (folder / name).write_bytes(raw)
    return f"/uploads/alerts/{name}"


def _record_fix(device: PersonDevice, data: schemas._GpsFix, now: datetime, track: bool = True,
                location: str | None = None) -> None:
    """
    Save a GPS fix as the glasses' position and, if a trip is in progress, on its path.

    `location` is the place's name if the sender knows it; otherwise it is looked up.
    """
    if location:
        device.last_location = location
    if data.has_fix:
        device.latitude, device.longitude = data.latitude, data.longitude
        device.location_updated_at = now
        if location:
            whereabouts.named(device.id, (data.latitude, data.longitude))
        whereabouts.follow(object_session(device), device)
        if track:
            record_trip_point(object_session(device), device, now)


def create_alert(db: Session, device: PersonDevice, title: str, description: str | None = None,
                 severity: str = "critical", image_base64: str | None = None, image_url: str | None = None,
                 location: str | None = None, latitude: float | None = None,
                 longitude: float | None = None) -> EmergencyAlert:
    """Raise an alert to every guardian, with the last known position if none is given."""
    if latitude is None:
        latitude, longitude = device.latitude, device.longitude
        fixed_at = _aware(device.location_updated_at)
        if latitude is not None and fixed_at and datetime.now(timezone.utc) - fixed_at > OLD_FIX:
            note = f"The position is from {inbox.spoken_time(fixed_at)}, so they may have moved."
            if description and description.rstrip()[-1:] not in ".!?":
                description = description.rstrip() + "."
            description = f"{description} {note}" if description else note
    if location is None:
        location = device.last_location if latitude is None else whereabouts.name_at(device, (latitude, longitude))
    if image_base64:
        try:
            image_url = _save_image(image_base64)
        except (HTTPException, OSError) as problem:   # damaged, too large, disk full: the alert matters more
            log.warning("Alert from %s without its picture: %s", device.device_code, problem)
    alert = EmergencyAlert(
        person_id=device.person_id, severity=severity, title=title, description=description,
        image_url=image_url,
        location_detected=location, latitude=latitude, longitude=longitude,
    )
    db.add(alert)
    if location is None and latitude is not None:
        whereabouts.name_alert(db, alert)
    return alert


@router.post("/{device_code}/status", response_model=schemas.DeviceStatusOut)
def report_status(data: schemas.DeviceStatusIn, device: PersonDevice = Depends(paired_device),
                  db: Session = Depends(get_db)):
    """Heartbeat: call every minute or so. Devices silent for 5 minutes show as offline.

    Send latitude/longitude (together) whenever the glasses have a GPS fix; the app shows
    them on a live map. Omit them to keep the last known position.
    """
    device.status = data.status
    if data.battery_level is not None:
        device.battery_level = data.battery_level
    now = datetime.now(timezone.utc)
    _record_fix(device, data, now, location=data.location)
    device.last_seen_at = now
    db.commit()
    return schemas.DeviceStatusOut(volume=NORMAL_VOLUME if device.volume is None else device.volume,
                                   waiting_messages=len(inbox.waiting_messages(db, device.person_id)),
                                   walking=walking.is_on(device), look_seconds=walking.LOOK_SECONDS)


@router.post("/{device_code}/alerts", status_code=201)
def raise_alert(data: schemas.DeviceAlertIn, device: PersonDevice = Depends(paired_device),
                db: Session = Depends(get_db)):
    now = datetime.now(timezone.utc)
    _record_fix(device, data, now, location=data.location)
    alert = create_alert(db, device, data.title, data.description, data.severity, data.image_base64,
                         data.image_url, data.location, data.latitude, data.longitude)
    device.last_seen_at = now
    device.status = "online"
    db.commit()
    if data.image_base64 and alert.image_url:
        emergency.explain_later(alert.id)
    return {"alert_id": alert.id}


def _complete_picture(raw: bytes) -> bool:
    """A whole JPEG or PNG; the camera sometimes hands over a frame that was cut short."""
    return (raw[:2] == b"\xff\xd8" and b"\xff\xd9" in raw[-64:]) or raw[:8] == b"\x89PNG\r\n\x1a\n"


def read_frames(uploads: list[UploadFile]) -> list[bytes]:
    """The usable frames of a burst, in order."""
    frames = [f.file.read(MAX_IMAGE_BYTES + 1) for f in uploads[:MAX_FRAMES]]
    return [f for f in frames if len(f) <= MAX_IMAGE_BYTES and _complete_picture(f)]


def add_live_photo(alert: EmergencyAlert, frames: list[bytes], frame_ms: int = FRAME_MS) -> None:
    """Attach a burst to an alert. Later bursts are added after the ones already there."""
    if not frames:
        return
    saved = [_store(f) for f in frames]
    live = json.loads(alert.live_photo) if alert.live_photo else {"frames": []}
    alert.live_photo = json.dumps({"frames": (live["frames"] + saved)[:2 * MAX_FRAMES], "frame_ms": frame_ms})
    if alert.image_url is None:
        # The still: a blurred JPEG of the same scene is smaller, so the largest is the sharpest.
        alert.image_url = saved[max(range(len(frames)), key=lambda i: len(frames[i]))]


@router.post("/{device_code}/alerts/{alert_id}/live-photo", response_model=schemas.LivePhotoOut, status_code=201)
def upload_live_photo(alert_id: int, frames: list[UploadFile] = File(description="JPEGs, oldest first"),
                      frame_ms: int = Form(FRAME_MS, ge=50, le=1000),
                      device: PersonDevice = Depends(paired_device), db: Session = Depends(get_db)):
    """
    The burst of pictures around an emergency, shown in the app like a Live Photo.

    Send the alert first and this after it, so slow Wi-Fi never delays the call for help.
    """
    alert = db.get(EmergencyAlert, alert_id)
    if alert is None or alert.person_id != device.person_id:
        raise HTTPException(status_code=404, detail="Alert not found for these glasses")
    usable = read_frames(frames)
    if not usable:
        raise HTTPException(status_code=422, detail="None of the frames is a complete JPEG or PNG")
    add_live_photo(alert, usable, frame_ms)
    db.commit()
    emergency.explain_later(alert.id)
    return schemas.LivePhotoOut(frames_saved=len(usable))


@router.post("/{device_code}/trip-progress", status_code=204)
def report_trip_progress(data: schemas.DeviceTripProgressIn, device: PersonDevice = Depends(paired_device),
                         db: Session = Depends(get_db)):
    trip = db.get(PlannedTrip, data.trip_id)
    if trip is None or trip.person_id != device.person_id:
        raise HTTPException(status_code=404, detail="Trip not found for these glasses")
    now = datetime.now(timezone.utc)
    status = data.status
    if status is None:
        if data.progress >= 100:
            status = "completed"
        elif trip.status == "scheduled" and data.progress > 0:
            status = "in_progress"
    was_running = trip.status == "in_progress"
    _record_fix(device, data, now, track=False)   # position first, so start/end points use this fix
    if status is not None and status != trip.status:
        apply_trip_status(trip, status, now)
    if trip.status == "in_progress" or (was_running and data.has_fix):
        # Path point; when the trip just completed, this is the arrival point.
        if data.has_fix and (not trip.points or (trip.points[-1].latitude, trip.points[-1].longitude)
                             != (data.latitude, data.longitude)):
            trip.points.append(TripPoint(latitude=data.latitude, longitude=data.longitude, recorded_at=now))
    if trip.status != "completed":
        trip.progress = data.progress
        if data.eta_minutes is not None:
            trip.eta_minutes = data.eta_minutes
        # Close enough to the destination? Then the trip ends here, whatever progress was sent.
        if data.has_fix:
            track_trip(db, trip, device, now, set_progress=False)
    device.last_seen_at = now
    device.status = "online"
    db.commit()


@router.post("/{device_code}/messages", status_code=201)
def send_message_from_glasses(data: schemas.DeviceMessageIn, device: PersonDevice = Depends(paired_device),
                              db: Session = Depends(get_db)):
    """A message from the person wearing the glasses to their guardians."""
    return {"message_id": inbox.send_to_guardian(db, device.person_id, data.content).id}
