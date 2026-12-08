"""
Endpoints called by the smart glasses themselves (not the parent app).

The glasses identify themselves with the code printed on them (the same code the
parent scans to pair them). If DEVICE_API_KEY is set in .env, every request must
also send it in the X-Device-Key header.
"""
import base64
import binascii
import os
import uuid
from datetime import datetime, timezone
from pathlib import Path

from fastapi import APIRouter, Depends, Header, HTTPException
from sqlalchemy.orm import Session, object_session

from app import schemas
from app.database import get_db
from app.models import EmergencyAlert, Message, PersonDevice, PlannedTrip, TripPoint
from app.deps import apply_trip_status, get_or_create_conversation, record_trip_point, track_trip

router = APIRouter(prefix="/api/devices", tags=["devices (glasses)"])

UPLOAD_DIR = Path(__file__).resolve().parent.parent.parent / "uploads"
MAX_IMAGE_BYTES = 5 * 1024 * 1024


def paired_device(
    device_code: str,
    x_device_key: str | None = Header(None),
    db: Session = Depends(get_db),
) -> PersonDevice:
    expected = os.getenv("DEVICE_API_KEY")
    if expected and x_device_key != expected:
        raise HTTPException(status_code=401, detail="Invalid device key")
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
    ext = ".png" if raw[:8] == b"\x89PNG\r\n\x1a\n" else ".jpg"
    folder = UPLOAD_DIR / "alerts"
    folder.mkdir(parents=True, exist_ok=True)
    name = f"{uuid.uuid4().hex}{ext}"
    (folder / name).write_bytes(raw)
    return f"/uploads/alerts/{name}"


def _record_fix(device: PersonDevice, data: schemas._GpsFix, now: datetime, track: bool = True) -> None:
    """Save a GPS fix as the glasses' position and, if a trip is in progress, on its path."""
    if data.has_fix:
        device.latitude, device.longitude = data.latitude, data.longitude
        device.location_updated_at = now
        if track:
            record_trip_point(object_session(device), device, now)


@router.post("/{device_code}/status", status_code=204)
def report_status(data: schemas.DeviceStatusIn, device: PersonDevice = Depends(paired_device),
                  db: Session = Depends(get_db)):
    """Heartbeat: call every minute or so. Devices silent for 5 minutes show as offline.

    Send latitude/longitude (together) whenever the glasses have a GPS fix; the app shows
    them on a live map. Omit them to keep the last known position.
    """
    device.status = data.status
    if data.battery_level is not None:
        device.battery_level = data.battery_level
    if data.location:
        device.last_location = data.location
    now = datetime.now(timezone.utc)
    _record_fix(device, data, now)
    device.last_seen_at = now
    db.commit()


@router.post("/{device_code}/alerts", status_code=201)
def raise_alert(data: schemas.DeviceAlertIn, device: PersonDevice = Depends(paired_device),
                db: Session = Depends(get_db)):
    image_url = _save_image(data.image_base64) if data.image_base64 else data.image_url
    alert = EmergencyAlert(
        person_id=device.person_id,
        severity=data.severity,
        title=data.title,
        description=data.description,
        image_url=image_url,
        location_detected=data.location or device.last_location,
        # Use this alert's fix, else the last known one, so the parent always sees a pin.
        latitude=data.latitude if data.has_fix else device.latitude,
        longitude=data.longitude if data.has_fix else device.longitude,
    )
    if data.location:
        device.last_location = data.location
    now = datetime.now(timezone.utc)
    _record_fix(device, data, now)
    device.last_seen_at = now
    device.status = "online"
    db.add(alert)
    db.commit()
    return {"alert_id": alert.id}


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
    """A message from the person wearing the glasses, posted to their main conversation."""
    conv = get_or_create_conversation(db, "person", device.person_id)
    msg = Message(conversation_id=conv.id, sender_id=None, content=data.content.strip())
    db.add(msg)
    db.commit()
    return {"message_id": msg.id}
