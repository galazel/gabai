from datetime import datetime, timezone

from sqlalchemy import (
    Boolean, Column, DateTime, Float, ForeignKey, Integer, String, Text
)
from sqlalchemy.orm import relationship

from app.database import Base


def utcnow():
    return datetime.now(timezone.utc)


class User(Base):
    """A guardian who signs in to the app."""
    __tablename__ = "users"

    id = Column(Integer, primary_key=True, index=True)
    email = Column(String, unique=True, index=True, nullable=False)
    name = Column(String, nullable=False)
    phone = Column(String, nullable=True)
    hashed_password = Column(String, nullable=True)  # Null if signed up via Google
    auth_provider = Column(String, default="LOCAL")  # "LOCAL" or "GOOGLE"
    language = Column(String(3), nullable=False, default="en", server_default="en")   # of the app: en | fil | ceb
    # Raising it ends every older sign-in. New accounts start at 1; those from before this column have 0, like
    # the tokens without a version, so such a token never opens a newer account that has the same email.
    token_version = Column(Integer, nullable=False, default=1, server_default="0")

    persons = relationship("Person", secondary="user_persons", back_populates="guardians")


class Person(Base):
    """Someone being looked after (usually a child) who wears the smart glasses."""
    __tablename__ = "persons"

    id = Column(Integer, primary_key=True, index=True)
    full_name = Column(String(50), nullable=False)
    relationship_label = Column("relationship", String(30), nullable=False, default="Child")
    address = Column(String(100), nullable=False)
    home_latitude = Column(Float, nullable=True)          # the address on the map, as picked by the guardian
    home_longitude = Column(Float, nullable=True)
    language = Column(String(3), nullable=False, default="en", server_default="en")   # the glasses speak it: en | fil | ceb
    created_at = Column(DateTime(timezone=True), default=utcnow, nullable=False)

    guardians = relationship("User", secondary="user_persons", back_populates="persons")
    device = relationship("PersonDevice", back_populates="person", uselist=False, cascade="all, delete-orphan")
    trips = relationship("PlannedTrip", back_populates="person", cascade="all, delete-orphan",
                         order_by="PlannedTrip.created_at.desc()")
    alerts = relationship("EmergencyAlert", back_populates="person", cascade="all, delete-orphan",
                          order_by="EmergencyAlert.created_at.desc()")
    reminders = relationship("Reminder", back_populates="person", cascade="all, delete-orphan")


class UserPerson(Base):
    """Which guardians can see which persons (many-to-many)."""
    __tablename__ = "user_persons"

    user_id = Column(Integer, ForeignKey("users.id", ondelete="CASCADE"), primary_key=True)
    person_id = Column(Integer, ForeignKey("persons.id", ondelete="CASCADE"), primary_key=True)
    created_at = Column(DateTime(timezone=True), default=utcnow, nullable=False)


class PersonDevice(Base):
    """The smart glasses paired to a person. device_code is the code printed on the glasses."""
    __tablename__ = "person_devices"

    id = Column(Integer, primary_key=True, index=True)
    person_id = Column(Integer, ForeignKey("persons.id", ondelete="CASCADE"), unique=True, nullable=False)
    device_code = Column(String(64), unique=True, index=True, nullable=False)
    status = Column(String(20), nullable=False, default="offline")  # "online" | "offline"
    battery_level = Column(Integer, nullable=True)                   # 0-100
    last_location = Column(String(100), nullable=True)
    latitude = Column(Float, nullable=True)                          # last GPS fix from the glasses
    longitude = Column(Float, nullable=True)
    location_updated_at = Column(DateTime(timezone=True), nullable=True)
    last_seen_at = Column(DateTime(timezone=True), nullable=True)
    volume = Column(Integer, nullable=True)                          # 0-100, set by voice; null = normal
    walking_until = Column(DateTime(timezone=True), nullable=True)   # walking mode is on until then; null = off
    paired_at = Column(DateTime(timezone=True), default=utcnow, nullable=False)

    person = relationship("Person", back_populates="device")


class PlannedTrip(Base):
    __tablename__ = "planned_trips"

    id = Column(Integer, primary_key=True, index=True)
    person_id = Column(Integer, ForeignKey("persons.id", ondelete="CASCADE"), index=True, nullable=False)
    created_by = Column(Integer, ForeignKey("users.id", ondelete="SET NULL"), nullable=True)
    title = Column(String(50), nullable=False)
    location = Column(String(100), nullable=False)
    status = Column(String(30), nullable=False, default="scheduled")  # scheduled | in_progress | completed | cancelled
    progress = Column(Integer, nullable=False, default=0)               # 0-100
    eta_minutes = Column(Integer, nullable=True)
    description = Column(String(100), nullable=True)
    created_at = Column(DateTime(timezone=True), default=utcnow, nullable=False)
    updated_at = Column(DateTime(timezone=True), default=utcnow, onupdate=utcnow, nullable=False)
    # Timing: how long the person actually took to get there.
    started_at = Column(DateTime(timezone=True), nullable=True)   # set when the trip goes in_progress
    arrived_at = Column(DateTime(timezone=True), nullable=True)   # set when it is completed
    duration_seconds = Column(Integer, nullable=True)             # arrived_at - started_at
    # Where the glasses were when the trip started and ended (the end point is the destination).
    start_latitude = Column(Float, nullable=True)
    start_longitude = Column(Float, nullable=True)
    end_latitude = Column(Float, nullable=True)
    end_longitude = Column(Float, nullable=True)
    # Where the trip is going, as given when it was planned (looked up from the address).
    destination_latitude = Column(Float, nullable=True)
    destination_longitude = Column(Float, nullable=True)

    person = relationship("Person", back_populates="trips")
    points = relationship("TripPoint", back_populates="trip", cascade="all, delete-orphan",
                          order_by="TripPoint.recorded_at")


class TripPoint(Base):
    """The path walked on a trip: one row per GPS fix the glasses sent while it was in progress."""
    __tablename__ = "trip_points"

    id = Column(Integer, primary_key=True, index=True)
    trip_id = Column(Integer, ForeignKey("planned_trips.id", ondelete="CASCADE"), index=True, nullable=False)
    latitude = Column(Float, nullable=False)
    longitude = Column(Float, nullable=False)
    recorded_at = Column(DateTime(timezone=True), default=utcnow, nullable=False)

    trip = relationship("PlannedTrip", back_populates="points")


class EmergencyAlert(Base):
    """An alert raised by a person's glasses. Visible to every guardian of that person."""
    __tablename__ = "emergency_alerts"

    id = Column(Integer, primary_key=True, index=True)
    person_id = Column(Integer, ForeignKey("persons.id", ondelete="CASCADE"), index=True, nullable=False)
    status = Column(String(20), nullable=False, default="active")       # active | acknowledged | resolved
    severity = Column(String(20), nullable=False, default="critical")   # critical | warning
    title = Column(String(100), nullable=False)
    description = Column(Text, nullable=True)
    image_url = Column(Text, nullable=True)
    live_photo = Column(Text, nullable=True)                         # JSON: {"frames": [urls], "frame_ms": 200}
    ai_explanation = Column(Text, nullable=True)                     # what the AI made of the pictures
    location_detected = Column(String(100), nullable=True)
    latitude = Column(Float, nullable=True)                          # where the glasses were
    longitude = Column(Float, nullable=True)
    is_read = Column(Boolean, nullable=False, default=False)
    created_at = Column(DateTime(timezone=True), default=utcnow, nullable=False, index=True)

    person = relationship("Person", back_populates="alerts")


class Reminder(Base):
    """Something the wearer asked the glasses to remind them of, e.g. taking medicine."""
    __tablename__ = "reminders"

    id = Column(Integer, primary_key=True, index=True)
    person_id = Column(Integer, ForeignKey("persons.id", ondelete="CASCADE"), index=True, nullable=False)
    text = Column(String(200), nullable=False)
    due_at = Column(DateTime(timezone=True), nullable=False)
    repeat = Column(String(10), nullable=False, default="once")   # once | daily
    done = Column(Boolean, nullable=False, default=False)
    created_at = Column(DateTime(timezone=True), default=utcnow, nullable=False)

    person = relationship("Person", back_populates="reminders")


class Conversation(Base):
    """
    A chat thread. One per person ("person"), per planned trip ("trip"),
    and per emergency alert ("emergency").
    """
    __tablename__ = "conversations"

    id = Column(Integer, primary_key=True, index=True)
    type = Column(String(20), nullable=False)  # person | trip | emergency
    person_id = Column(Integer, ForeignKey("persons.id", ondelete="CASCADE"), index=True, nullable=False)
    planned_trip_id = Column(Integer, ForeignKey("planned_trips.id", ondelete="CASCADE"), nullable=True)
    alert_id = Column(Integer, ForeignKey("emergency_alerts.id", ondelete="CASCADE"), nullable=True)
    created_at = Column(DateTime(timezone=True), default=utcnow, nullable=False)

    messages = relationship("Message", back_populates="conversation", cascade="all, delete-orphan",
                            order_by="Message.created_at")


class Message(Base):
    __tablename__ = "messages"

    id = Column(Integer, primary_key=True, index=True)
    conversation_id = Column(Integer, ForeignKey("conversations.id", ondelete="CASCADE"), index=True, nullable=False)
    # Null sender_id means the message came from the person's glasses, not a guardian.
    sender_id = Column(Integer, ForeignKey("users.id", ondelete="CASCADE"), nullable=True)
    content = Column(Text, nullable=False)
    media_url = Column(Text, nullable=True)
    is_read = Column(Boolean, nullable=False, default=False)
    # When the glasses read a guardian's message aloud (separate from is_read, which the app sets).
    heard_at = Column(DateTime(timezone=True), nullable=True)
    announced_at = Column(DateTime(timezone=True), nullable=True)   # "You have one message from ..."
    created_at = Column(DateTime(timezone=True), default=utcnow, nullable=False)

    conversation = relationship("Conversation", back_populates="messages")
    sender = relationship("User")
