"""Shared dependencies: the signed-in user, access checks and response builders."""
import json
import math
import os
from datetime import datetime, timedelta, timezone

from fastapi import Depends, HTTPException
from sqlalchemy import func
from sqlalchemy.orm import Session, object_session

from app import auth, schemas
from app.database import get_db
from app.models import (
    Conversation, EmergencyAlert, Message, Person, PersonDevice, PlannedTrip, TripPoint, User, UserPerson
)

def normalize_email(email: str) -> str:
    """Emails are matched without regard to case or surrounding spaces: A@B.com is a@b.com."""
    return email.strip().lower()


def find_user_by_email(db: Session, email: str) -> User | None:
    """The account for this email, matching any capitalisation (older rows may be mixed case)."""
    return db.query(User).filter(func.lower(User.email) == normalize_email(email)).first()


def email_taken_message(existing: User) -> str:
    if existing.auth_provider == "GOOGLE":
        return "An account with this email already exists. Sign in with Google instead."
    return "An account with this email already exists. Sign in instead."


# A device that hasn't checked in for this long is shown as offline.
DEVICE_OFFLINE_AFTER = timedelta(minutes=5)


def get_current_user(payload: dict = Depends(auth.token_payload), db: Session = Depends(get_db)) -> User:
    if "uid" in payload:
        user = db.get(User, payload["uid"])
    else:   # signed in before tokens had an id: replaced at the next check for alerts, and gone in 7 days
        user = find_user_by_email(db, payload["sub"])
    if user is None:
        raise HTTPException(status_code=401, detail="Account no longer exists")
    if payload.get("ver", 0) != user.token_version:
        raise HTTPException(status_code=401, detail="Sign in again")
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
        latitude=device.latitude,
        longitude=device.longitude,
        location_updated_at=_aware(device.location_updated_at),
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
        home_latitude=person.home_latitude,
        home_longitude=person.home_longitude,
        language=person.language,
        device=device_out(person.device),
        unread_alerts=unread or 0,
        open_alerts=db.query(func.count(EmergencyAlert.id))
        .filter(EmergencyAlert.person_id == person.id, EmergencyAlert.status == "active").scalar() or 0,
        active_trip=schemas.TripSummary(id=active.id, title=active.title, status=active.status,
                                        progress=active.progress) if active else None,
    )


def apply_trip_status(trip: PlannedTrip, status: str, now: datetime) -> None:
    """Change a trip's status and record its timing (start, arrival, how long it took)."""
    device = trip.person.device
    fix = (device.latitude, device.longitude) if device and device.latitude is not None else (None, None)
    if status == "in_progress":
        # Re-opened after arriving: the old arrival no longer counts.
        trip.arrived_at = trip.duration_seconds = None
        trip.end_latitude = trip.end_longitude = None
    if status == "in_progress" and trip.started_at is None:
        trip.started_at = now
        trip.start_latitude, trip.start_longitude = fix
        if fix[0] is not None and not trip.points:
            # The path begins where the trip started.
            trip.points.append(TripPoint(latitude=fix[0], longitude=fix[1], recorded_at=now))
    elif status == "completed" and trip.status != "completed":
        trip.started_at = trip.started_at or now
        trip.arrived_at = now
        trip.duration_seconds = max(0, int((now - _aware(trip.started_at)).total_seconds()))
        trip.end_latitude, trip.end_longitude = fix
        trip.progress, trip.eta_minutes = 100, 0
    elif status == "scheduled":  # reset
        trip.started_at = trip.arrived_at = trip.duration_seconds = None
        trip.start_latitude = trip.start_longitude = trip.end_latitude = trip.end_longitude = None
    trip.status = status


def record_trip_point(db: Session, device: PersonDevice, now: datetime) -> None:
    """Add the glasses' current fix to the path of the person's trip in progress, if any."""
    if device.latitude is None or device.longitude is None:
        return
    trip = (
        db.query(PlannedTrip)
        .filter(PlannedTrip.person_id == device.person_id, PlannedTrip.status == "in_progress")
        .order_by(PlannedTrip.updated_at.desc())
        .first()
    )
    if trip is None:
        return
    last = trip.points[-1] if trip.points else None
    if last and (last.latitude, last.longitude) == (device.latitude, device.longitude):
        return  # standing still: don't store the same spot again
    trip.points.append(TripPoint(latitude=device.latitude, longitude=device.longitude, recorded_at=now))
    track_trip(db, trip, device, now)


# A trip ends by itself once the glasses come this close to the destination. GPS on a
# phone-class receiver is usually good to 5-20 m, so 40 m avoids missing the arrival.
ARRIVAL_RADIUS_M = float(os.getenv("ARRIVAL_RADIUS_M", "40"))


def distance_m(lat1: float, lon1: float, lat2: float, lon2: float) -> float:
    """Great-circle distance in metres."""
    r = 6_371_000
    p1, p2 = math.radians(lat1), math.radians(lat2)
    dp, dl = p2 - p1, math.radians(lon2 - lon1)
    a = math.sin(dp / 2) ** 2 + math.cos(p1) * math.cos(p2) * math.sin(dl / 2) ** 2
    return 2 * r * math.asin(math.sqrt(a))


def trip_destination(db: Session | None, trip: PlannedTrip) -> tuple[float, float] | None:
    """The planned destination, else where this or an earlier trip to the same place ended."""
    if trip.destination_latitude is not None:
        return trip.destination_latitude, trip.destination_longitude
    if trip.end_latitude is not None:
        return trip.end_latitude, trip.end_longitude
    if db is not None:
        last = (_same_place_trips(db, trip).filter(PlannedTrip.end_latitude.isnot(None))
                .order_by(PlannedTrip.arrived_at.desc()).first())
        if last:
            return last.end_latitude, last.end_longitude
    return None


def track_trip(db: Session, trip: PlannedTrip, device: PersonDevice, now: datetime,
               set_progress: bool = True) -> None:
    """After a new fix on a running trip: finish it on arrival, else update progress by distance."""
    if trip.status != "in_progress" or device.latitude is None:
        return
    dest = trip_destination(db, trip)
    if dest is None:
        return
    left = distance_m(device.latitude, device.longitude, *dest)
    if left <= ARRIVAL_RADIUS_M:
        apply_trip_status(trip, "completed", now)
        return
    if set_progress and trip.start_latitude is not None:
        total = distance_m(trip.start_latitude, trip.start_longitude, *dest)
        if total > ARRIVAL_RADIUS_M:
            trip.progress = max(0, min(99, round(100 * (1 - (left - ARRIVAL_RADIUS_M) / (total - ARRIVAL_RADIUS_M)))))


def _same_place_trips(db: Session, trip: PlannedTrip):
    """This person's other completed trips to the same place (same destination text)."""
    return (
        db.query(PlannedTrip)
        .filter(PlannedTrip.person_id == trip.person_id, PlannedTrip.id != trip.id,
                PlannedTrip.status == "completed",
                func.lower(PlannedTrip.location) == trip.location.strip().lower())
    )


def trip_out(trip: PlannedTrip, detail: bool = False) -> schemas.TripOut:
    db = object_session(trip)
    typical = None
    dest = trip_destination(db, trip) or (None, None)
    if db is not None:
        avg = _same_place_trips(db, trip).filter(PlannedTrip.duration_seconds.isnot(None)).with_entities(
            func.avg(PlannedTrip.duration_seconds)).scalar()
        typical = max(1, round(avg / 60)) if avg is not None else None
    return schemas.TripOut(
        id=trip.id, person_id=trip.person_id, person_name=trip.person.full_name,
        title=trip.title, location=trip.location, status=trip.status, progress=trip.progress,
        eta_minutes=trip.eta_minutes, description=trip.description,
        created_at=_aware(trip.created_at), updated_at=_aware(trip.updated_at),
        device=device_out(trip.person.device),
        started_at=_aware(trip.started_at), arrived_at=_aware(trip.arrived_at),
        duration_seconds=trip.duration_seconds, typical_minutes=typical,
        start_latitude=trip.start_latitude, start_longitude=trip.start_longitude,
        destination_latitude=dest[0], destination_longitude=dest[1],
        path=[schemas.TripPointOut(latitude=p.latitude, longitude=p.longitude, recorded_at=_aware(p.recorded_at))
              for p in trip.points] if detail else [],
    )


def alert_out(alert: EmergencyAlert) -> schemas.AlertOut:
    live = json.loads(alert.live_photo) if alert.live_photo else {}
    return schemas.AlertOut(
        live_frames=live.get("frames", []), live_frame_ms=live.get("frame_ms", 200),
        ai_explanation=alert.ai_explanation,
        id=alert.id, person_id=alert.person_id, person_name=alert.person.full_name,
        status=alert.status, severity=alert.severity, title=alert.title,
        description=alert.description, image_url=alert.image_url,
        location_detected=alert.location_detected,
        latitude=alert.latitude, longitude=alert.longitude, is_read=alert.is_read,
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
        heard_at=_aware(msg.heard_at) if msg.heard_at else None,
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
