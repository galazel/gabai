"""A single planned trip: details, status changes and its chat thread."""
from datetime import datetime, timezone

from fastapi import APIRouter, Depends, Response
from sqlalchemy.orm import Session

from app import schemas
from app.database import get_db
from app.deps import apply_trip_status, get_current_user, get_or_create_conversation, trip_for_user, trip_out
from app.models import User

router = APIRouter(prefix="/api/trips", tags=["trips"])


@router.get("/{trip_id}", response_model=schemas.TripOut)
def get_trip(trip_id: int, user: User = Depends(get_current_user), db: Session = Depends(get_db)):
    return trip_out(trip_for_user(db, user, trip_id), detail=True)


@router.patch("/{trip_id}", response_model=schemas.TripOut)
def update_trip(trip_id: int, data: schemas.TripUpdate,
                user: User = Depends(get_current_user), db: Session = Depends(get_db)):
    trip = trip_for_user(db, user, trip_id)
    if data.status is not None:
        apply_trip_status(trip, data.status, datetime.now(timezone.utc))
    if data.progress is not None:
        trip.progress = data.progress
    if data.eta_minutes is not None:
        trip.eta_minutes = data.eta_minutes
    if data.destination_latitude is not None:
        trip.destination_latitude = data.destination_latitude
        trip.destination_longitude = data.destination_longitude
    db.commit()
    db.refresh(trip)
    return trip_out(trip, detail=True)


@router.delete("/{trip_id}", status_code=204)
def delete_trip(trip_id: int, user: User = Depends(get_current_user), db: Session = Depends(get_db)):
    db.delete(trip_for_user(db, user, trip_id))
    db.commit()
    return Response(status_code=204)


@router.get("/{trip_id}/conversation", response_model=schemas.ConversationOut)
def trip_conversation(trip_id: int, user: User = Depends(get_current_user), db: Session = Depends(get_db)):
    trip = trip_for_user(db, user, trip_id)
    conv = get_or_create_conversation(db, "trip", trip.person_id, trip_id=trip.id)
    return schemas.ConversationOut(id=conv.id, type=conv.type, person_id=trip.person_id,
                                   title=f"{trip.person.full_name} · {trip.title}")
