"""Shared dependencies: the signed-in user, access checks and response builders."""
from datetime import datetime, timedelta, timezone

from fastapi import Depends, HTTPException
from sqlalchemy import func
from sqlalchemy.orm import Session

from app import auth, schemas
from app.database import get_db
from app.models import (
    Conversation, EmergencyAlert, Message, Person, PersonDevice, PlannedTrip, User, UserPerson
)

# A device that hasn't checked in for this long is shown as offline.
DEVICE_OFFLINE_AFTER = timedelta(minutes=5)


def get_current_user(email: str = Depends(auth.get_current_user_email), db: Session = Depends(get_db)) -> User:
    user = db.query(User).filter(User.email == email).first()
    if user is None:
        raise HTTPException(status_code=401, detail="Account no longer exists")
    return user


# ---------------------------------------------------------------- access checks

def person_for_user(db: Session, user: User, person_id: int) -> Person:
    person = (
        db.query(Person)
        .join(UserPerson, UserPerson.person_id == Person.id)
        .filter(Person.id == person_id, UserPerson.user_id == user.id)
        .first()
    )
    if person is None:
        raise HTTPException(status_code=404, detail="Person not found")
    return person


def trip_for_user(db: Session, user: User, trip_id: int) -> PlannedTrip:
    trip = db.get(PlannedTrip, trip_id)
    if trip is None:
        raise HTTPException(status_code=404, detail="Trip not found")
    person_for_user(db, user, trip.person_id)
    return trip


def alert_for_user(db: Session, user: User, alert_id: int) -> EmergencyAlert:
    alert = db.get(EmergencyAlert, alert_id)
    if alert is None:
        raise HTTPException(status_code=404, detail="Alert not found")
    person_for_user(db, user, alert.person_id)
    return alert


def conversation_for_user(db: Session, user: User, conversation_id: int) -> Conversation:
    conv = db.get(Conversation, conversation_id)
    if conv is None:
        raise HTTPException(status_code=404, detail="Conversation not found")
    person_for_user(db, user, conv.person_id)
    return conv


def user_person_ids(db: Session, user: User) -> list[int]:
    return [pid for (pid,) in db.query(UserPerson.person_id).filter(UserPerson.user_id == user.id)]


# ---------------------------------------------------------------- builders

def _aware(dt: datetime | None) -> datetime | None:
    if dt is not None and dt.tzinfo is None:
        return dt.replace(tzinfo=timezone.utc)
    return dt


def device_out(device: PersonDevice | None) -> schemas.DeviceOut | None:
    if device is None:
        return None
    last_seen = _aware(device.last_seen_at)
    stale = last_seen is None or datetime.now(timezone.utc) - last_seen > DEVICE_OFFLINE_AFTER
    return schemas.DeviceOut(
        device_code=device.device_code,
        status="offline" if stale else device.status,
        battery_level=device.battery_level,
        last_location=device.last_location,
        last_seen_at=last_seen,
    )


def person_out(db: Session, person: Person) -> schemas.PersonOut:
    unread = (
        db.query(func.count(EmergencyAlert.id))
        .filter(EmergencyAlert.person_id == person.id, EmergencyAlert.is_read.is_(False))
        .scalar()
    )
    active = (
        db.query(PlannedTrip)
        .filter(PlannedTrip.person_id == person.id, PlannedTrip.status == "in_progress")
        .order_by(PlannedTrip.updated_at.desc())
        .first()
    )
    return schemas.PersonOut(
        id=person.id,
        full_name=person.full_name,
        relationship=person.relationship_label,
        address=person.address,
        device=device_out(person.device),
        unread_alerts=unread or 0,
        active_trip=schemas.TripSummary(id=active.id, title=active.title, status=active.status,
                                        progress=active.progress) if active else None,
    )


def trip_out(trip: PlannedTrip) -> schemas.TripOut:
    return schemas.TripOut(
        id=trip.id, person_id=trip.person_id, person_name=trip.person.full_name,
        title=trip.title, location=trip.location, status=trip.status, progress=trip.progress,
        eta_minutes=trip.eta_minutes, description=trip.description,
        created_at=_aware(trip.created_at), updated_at=_aware(trip.updated_at),
    )


def alert_out(alert: EmergencyAlert) -> schemas.AlertOut:
    return schemas.AlertOut(
        id=alert.id, person_id=alert.person_id, person_name=alert.person.full_name,
        status=alert.status, severity=alert.severity, title=alert.title,
        description=alert.description, image_url=alert.image_url,
        location_detected=alert.location_detected, is_read=alert.is_read,
        created_at=_aware(alert.created_at),
    )


def message_out(msg: Message, viewer: User, person: Person) -> schemas.MessageOut:
    from_device = msg.sender_id is None
    return schemas.MessageOut(
        id=msg.id,
        content=msg.content,
        media_url=msg.media_url,
        sender_name=person.full_name if from_device else (msg.sender.name if msg.sender else "Guardian"),
        is_mine=msg.sender_id == viewer.id,
        from_device=from_device,
        created_at=_aware(msg.created_at),
    )


def get_or_create_conversation(
    db: Session, kind: str, person_id: int, trip_id: int | None = None, alert_id: int | None = None
) -> Conversation:
    conv = (
        db.query(Conversation)
        .filter(
            Conversation.type == kind,
            Conversation.person_id == person_id,
            Conversation.planned_trip_id.is_(None) if trip_id is None else Conversation.planned_trip_id == trip_id,
            Conversation.alert_id.is_(None) if alert_id is None else Conversation.alert_id == alert_id,
        )
        .first()
    )
    if conv is None:
        conv = Conversation(type=kind, person_id=person_id, planned_trip_id=trip_id, alert_id=alert_id)
        db.add(conv)
        db.commit()
        db.refresh(conv)
    return conv
