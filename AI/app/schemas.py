"""Request and response shapes for the API. Field names match what the Android app sends/reads."""
from datetime import datetime
from typing import Literal

from pydantic import BaseModel, EmailStr, Field, field_validator


def _strip(v):
    return v.strip() if isinstance(v, str) else v


# ---------------------------------------------------------------- users

class ProfileOut(BaseModel):
    id: int
    email: str
    name: str
    phone: str | None
    provider: str


class ProfileUpdate(BaseModel):
    name: str | None = Field(None, min_length=2, max_length=60)
    email: EmailStr | None = None
    phone: str | None = Field(None, max_length=20)
    new_password: str | None = Field(None, min_length=8, max_length=128)

    _s = field_validator("name", "phone", mode="before")(_strip)


class ProfileUpdateOut(ProfileOut):
    # A new token is returned because tokens are tied to the email address.
    access_token: str


# ---------------------------------------------------------------- persons & devices

class PersonIn(BaseModel):
    full_name: str = Field(min_length=2, max_length=50)
    relationship: str = Field(min_length=1, max_length=30)
    address: str = Field(min_length=1, max_length=100)

    _s = field_validator("full_name", "relationship", "address", mode="before")(_strip)


class PersonUpdate(BaseModel):
    full_name: str | None = Field(None, min_length=2, max_length=50)
    relationship: str | None = Field(None, min_length=1, max_length=30)
    address: str | None = Field(None, min_length=1, max_length=100)

    _s = field_validator("full_name", "relationship", "address", mode="before")(_strip)


class DeviceOut(BaseModel):
    device_code: str
    status: str
    battery_level: int | None
    last_location: str | None
    last_seen_at: datetime | None


class TripSummary(BaseModel):
    id: int
    title: str
    status: str
    progress: int


class PersonOut(BaseModel):
    id: int
    full_name: str
    relationship: str
    address: str
    device: DeviceOut | None
    unread_alerts: int
    active_trip: TripSummary | None


class PairDeviceIn(BaseModel):
    device_code: str = Field(min_length=4, max_length=64)

    _s = field_validator("device_code", mode="before")(lambda v: v.strip().upper() if isinstance(v, str) else v)


# ---------------------------------------------------------------- trips

TripStatus = Literal["scheduled", "in_progress", "completed", "cancelled"]


class TripIn(BaseModel):
    title: str = Field(min_length=1, max_length=50)
    location: str = Field(min_length=1, max_length=100)
    description: str | None = Field(None, max_length=100)

    _s = field_validator("title", "location", "description", mode="before")(_strip)


class TripUpdate(BaseModel):
    status: TripStatus | None = None
    progress: int | None = Field(None, ge=0, le=100)
    eta_minutes: int | None = Field(None, ge=0)


class TripOut(BaseModel):
    id: int
    person_id: int
    person_name: str
    title: str
    location: str
    status: str
    progress: int
    eta_minutes: int | None
    description: str | None
    created_at: datetime
    updated_at: datetime


# ---------------------------------------------------------------- alerts

class AlertOut(BaseModel):
    id: int
    person_id: int
    person_name: str
    status: str
    severity: str
    title: str
    description: str | None
    image_url: str | None
    location_detected: str | None
    is_read: bool
    created_at: datetime


class AlertUpdate(BaseModel):
    status: Literal["active", "acknowledged", "resolved"]


# ---------------------------------------------------------------- conversations

class ConversationOut(BaseModel):
    id: int
    type: str
    person_id: int
    title: str


class MessageIn(BaseModel):
    content: str = Field(min_length=1, max_length=2000)

    _s = field_validator("content", mode="before")(_strip)


class MessageOut(BaseModel):
    id: int
    content: str
    media_url: str | None
    sender_name: str
    is_mine: bool
    from_device: bool
    created_at: datetime


# ---------------------------------------------------------------- device-side (glasses)

class DeviceStatusIn(BaseModel):
    status: Literal["online", "offline"] = "online"
    battery_level: int | None = Field(None, ge=0, le=100)
    location: str | None = Field(None, max_length=100)


class DeviceAlertIn(BaseModel):
    title: str = Field(min_length=1, max_length=100)
    description: str | None = None
    severity: Literal["critical", "warning"] = "critical"
    location: str | None = Field(None, max_length=100)
    image_url: str | None = None
    image_base64: str | None = None  # JPEG/PNG bytes, base64-encoded; saved under /uploads


class DeviceTripProgressIn(BaseModel):
    trip_id: int
    progress: int = Field(ge=0, le=100)
    eta_minutes: int | None = Field(None, ge=0)
    status: TripStatus | None = None


class DeviceMessageIn(BaseModel):
    content: str = Field(min_length=1, max_length=2000)
