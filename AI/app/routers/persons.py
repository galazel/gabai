"""People a guardian looks after, their glasses, and their planned trips."""
from fastapi import APIRouter, Depends, HTTPException, Response
from sqlalchemy.orm import Session

from app import schemas
from app.database import get_db
from app.deps import (
    get_current_user, get_or_create_conversation, person_for_user, person_out, trip_out, user_person_ids
)
from app.models import Person, PersonDevice, PlannedTrip, User, UserPerson

router = APIRouter(prefix="/api/persons", tags=["persons"])


@router.get("", response_model=list[schemas.PersonOut])
def list_persons(user: User = Depends(get_current_user), db: Session = Depends(get_db)):
    ids = user_person_ids(db, user)
    persons = db.query(Person).filter(Person.id.in_(ids)).order_by(Person.created_at).all() if ids else []
    return [person_out(db, p) for p in persons]


@router.post("", response_model=schemas.PersonOut, status_code=201)
def create_person(data: schemas.PersonIn, user: User = Depends(get_current_user), db: Session = Depends(get_db)):
    person = Person(full_name=data.full_name, relationship_label=data.relationship, address=data.address,
                    home_latitude=data.home_latitude, home_longitude=data.home_longitude,
                    language=data.language)
    db.add(person)
    db.flush()
    db.add(UserPerson(user_id=user.id, person_id=person.id))
    db.commit()
    db.refresh(person)
    return person_out(db, person)


@router.get("/{person_id}", response_model=schemas.PersonOut)
def get_person(person_id: int, user: User = Depends(get_current_user), db: Session = Depends(get_db)):
    return person_out(db, person_for_user(db, user, person_id))


@router.patch("/{person_id}", response_model=schemas.PersonOut)
def update_person(person_id: int, data: schemas.PersonUpdate,
                  user: User = Depends(get_current_user), db: Session = Depends(get_db)):
    person = person_for_user(db, user, person_id)
    if data.full_name is not None:
        person.full_name = data.full_name
    if data.relationship is not None:
        person.relationship_label = data.relationship
    if data.home_latitude is not None:
        person.home_latitude, person.home_longitude = data.home_latitude, data.home_longitude
    elif data.address is not None and data.address != person.address:
        person.home_latitude = person.home_longitude = None      # the old pin isn't this address
    if data.address is not None:
        person.address = data.address
    if data.language is not None:
        person.language = data.language
    db.commit()
    db.refresh(person)
    return person_out(db, person)


@router.delete("/{person_id}", status_code=204)
def delete_person(person_id: int, user: User = Depends(get_current_user), db: Session = Depends(get_db)):
    person = person_for_user(db, user, person_id)
    db.delete(person)
    db.commit()
    return Response(status_code=204)


# ---------------------------------------------------------------- glasses

@router.post("/{person_id}/device", response_model=schemas.PersonOut)
def pair_device(person_id: int, data: schemas.PairDeviceIn,
                user: User = Depends(get_current_user), db: Session = Depends(get_db)):
    """Pair the glasses whose code was scanned. A code can only belong to one person."""
    person = person_for_user(db, user, person_id)
    existing = db.query(PersonDevice).filter(PersonDevice.device_code == data.device_code).first()
    if existing is not None and existing.person_id != person.id:
        raise HTTPException(status_code=409, detail="These glasses are already paired to someone else")
    if person.device is not None and person.device.device_code != data.device_code:
        db.delete(person.device)
        db.flush()
    if existing is None:
        db.add(PersonDevice(person_id=person.id, device_code=data.device_code))
    db.commit()
    db.refresh(person)
    return person_out(db, person)


@router.delete("/{person_id}/device", response_model=schemas.PersonOut)
def unpair_device(person_id: int, user: User = Depends(get_current_user), db: Session = Depends(get_db)):
    person = person_for_user(db, user, person_id)
    if person.device is not None:
        db.delete(person.device)
        db.commit()
        db.refresh(person)
    return person_out(db, person)


# ---------------------------------------------------------------- trips

@router.get("/{person_id}/trips", response_model=list[schemas.TripOut])
def list_trips(person_id: int, user: User = Depends(get_current_user), db: Session = Depends(get_db)):
    person = person_for_user(db, user, person_id)
    return [trip_out(t) for t in person.trips]


@router.post("/{person_id}/trips", response_model=schemas.TripOut, status_code=201)
def create_trip(person_id: int, data: schemas.TripIn,
                user: User = Depends(get_current_user), db: Session = Depends(get_db)):
    person = person_for_user(db, user, person_id)
    trip = PlannedTrip(person_id=person.id, created_by=user.id, title=data.title,
                       location=data.location, description=data.description,
                       destination_latitude=data.destination_latitude,
                       destination_longitude=data.destination_longitude)
    db.add(trip)
    db.commit()
    db.refresh(trip)
    return trip_out(trip)


# ---------------------------------------------------------------- chat

@router.get("/{person_id}/conversation", response_model=schemas.ConversationOut)
def person_conversation(person_id: int, user: User = Depends(get_current_user), db: Session = Depends(get_db)):
    person = person_for_user(db, user, person_id)
    conv = get_or_create_conversation(db, "person", person.id)
    return schemas.ConversationOut(id=conv.id, type=conv.type, person_id=person.id, title=person.full_name)
