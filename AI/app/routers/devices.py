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
from sqlalchemy.orm import Session

from app import schemas
from app.database import get_db
from app.models import EmergencyAlert, Message, PersonDevice, PlannedTrip
from app.deps import get_or_create_conversation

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


@router.post("/{device_code}/status", status_code=204)
def report_status(data: schemas.DeviceStatusIn, device: PersonDevice = Depends(paired_device),
                  db: Session = Depends(get_db)):
    """Heartbeat: call every minute or so. Devices silent for 5 minutes show as offline."""
    device.status = data.status
    if data.battery_level is not None:
        device.battery_level = data.battery_level
    if data.location:
        device.last_location = data.location
    device.last_seen_at = datetime.now(timezone.utc)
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
    )
    if data.location:
        device.last_location = data.location
    device.last_seen_at = datetime.now(timezone.utc)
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
    trip.progress = data.progress
    if data.eta_minutes is not None:
        trip.eta_minutes = data.eta_minutes
    if data.status is not None:
        trip.status = data.status
    elif trip.status == "scheduled" and data.progress > 0:
        trip.status = "in_progress"
    if data.progress >= 100 and data.status is None:
        trip.status = "completed"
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
