"""Request and response shapes for the API. Field names match what the Android app sends/reads."""
from datetime import datetime
from typing import Literal

from pydantic import BaseModel, EmailStr, Field, field_validator, model_validator

from app.phrases import Language


def _strip(v):
    return v.strip() if isinstance(v, str) else v


# ---------------------------------------------------------------- users

class ProfileOut(BaseModel):
    id: int
    email: str
    name: str
    phone: str | None
    provider: str
    language: str


class ProfileUpdate(BaseModel):
    name: str | None = Field(None, min_length=2, max_length=60)
    email: EmailStr | None = None
    phone: str | None = Field(None, max_length=20)
    new_password: str | None = None      # checked by auth.check_new_password
    language: Language | None = None      # of the app, and of the AI's explanation of an alert

    _s = field_validator("name", "phone", mode="before")(_strip)


class ProfileUpdateOut(ProfileOut):
    # A new token is returned because tokens are tied to the email address.
    access_token: str


# ---------------------------------------------------------------- persons & devices

class _HomePin(BaseModel):
    """Where the address is on the map; latitude and longitude must come together."""
    home_latitude: float | None = Field(None, ge=-90, le=90)
    home_longitude: float | None = Field(None, ge=-180, le=180)

    @model_validator(mode="after")
    def _both_or_neither(self):
        if (self.home_latitude is None) != (self.home_longitude is None):
            raise ValueError("Send home_latitude and home_longitude together")
        return self


class PersonIn(_HomePin):
    full_name: str = Field(min_length=2, max_length=50)
    relationship: str = Field(min_length=1, max_length=30)
    address: str = Field(min_length=1, max_length=100)
    language: Language = "en"      # what the glasses speak

    _s = field_validator("full_name", "relationship", "address", mode="before")(_strip)


class PersonUpdate(_HomePin):
    full_name: str | None = Field(None, min_length=2, max_length=50)
    relationship: str | None = Field(None, min_length=1, max_length=30)
    address: str | None = Field(None, min_length=1, max_length=100)
    language: Language | None = None

    _s = field_validator("full_name", "relationship", "address", mode="before")(_strip)


class DeviceOut(BaseModel):
    device_code: str
    status: str
    battery_level: int | None
    last_location: str | None
    latitude: float | None = None
    longitude: float | None = None
    location_updated_at: datetime | None = None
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
    home_latitude: float | None
    home_longitude: float | None
    language: str
    device: DeviceOut | None
    unread_alerts: int
    open_alerts: int          # nobody has said yet that they are handling these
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
    # Optional map point for the destination; latitude and longitude come together.
    destination_latitude: float | None = Field(None, ge=-90, le=90)
    destination_longitude: float | None = Field(None, ge=-180, le=180)

    @model_validator(mode="after")
    def _both_or_neither(self):
        if (self.destination_latitude is None) != (self.destination_longitude is None):
            raise ValueError("Send destination_latitude and destination_longitude together")
        return self

    _s = field_validator("title", "location", "description", mode="before")(_strip)


class TripUpdate(BaseModel):
    status: TripStatus | None = None
    progress: int | None = Field(None, ge=0, le=100)
    eta_minutes: int | None = Field(None, ge=0)
    # Move the destination pin (both together).
    destination_latitude: float | None = Field(None, ge=-90, le=90)
    destination_longitude: float | None = Field(None, ge=-180, le=180)

    @model_validator(mode="after")
    def _both_or_neither(self):
        if (self.destination_latitude is None) != (self.destination_longitude is None):
            raise ValueError("Send destination_latitude and destination_longitude together")
        return self


class TripPointOut(BaseModel):
    latitude: float
    longitude: float
    recorded_at: datetime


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
    device: DeviceOut | None = None  # the glasses wearing person's live position, for the trip map
    started_at: datetime | None = None
    arrived_at: datetime | None = None
    duration_seconds: int | None = None      # how long this trip took (completed trips)
    typical_minutes: int | None = None       # average of this person's past trips to the same place
    start_latitude: float | None = None        # where the glasses were when the trip started
    start_longitude: float | None = None
    destination_latitude: float | None = None  # planned point, else where this/an earlier trip here ended
    destination_longitude: float | None = None
    path: list[TripPointOut] = []            # only filled by GET /api/trips/{id}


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
    live_frames: list[str] = []      # the moments around the photo, in order, to play as a live photo
    live_frame_ms: int = 200         # how long each frame is shown
    ai_explanation: str | None = None   # arrives a few seconds after the pictures
    location_detected: str | None
    latitude: float | None = None
    longitude: float | None = None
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
    heard_at: datetime | None = None   # when the glasses read a guardian's message aloud
    created_at: datetime


# ---------------------------------------------------------------- device-side (glasses)

class _GpsFix(BaseModel):
    """Optional GPS fix; latitude and longitude must come together."""
    latitude: float | None = Field(None, ge=-90, le=90)
    longitude: float | None = Field(None, ge=-180, le=180)

    @model_validator(mode="after")
    def _both_or_neither(self):
        if (self.latitude is None) != (self.longitude is None):
            raise ValueError("Send latitude and longitude together")
        return self

    @property
    def has_fix(self) -> bool:
        return self.latitude is not None and self.longitude is not None


class DeviceStatusIn(_GpsFix):
    status: Literal["online", "offline"] = "online"
    battery_level: int | None = Field(None, ge=0, le=100)
    location: str | None = Field(None, max_length=100)


class DeviceStatusOut(BaseModel):
    volume: int               # 0-100, how loud the glasses should speak
    waiting_messages: int     # guardian messages not read aloud yet
    walking: bool             # walking mode is on: send a picture to /look every look_seconds
    look_seconds: int


class DeviceAlertIn(_GpsFix):
    title: str = Field(min_length=1, max_length=100)
    description: str | None = None
    severity: Literal["critical", "warning"] = "critical"
    location: str | None = Field(None, max_length=100)
    image_url: str | None = None     # http(s) address of a picture kept somewhere else
    image_base64: str | None = None  # JPEG/PNG bytes, base64-encoded; saved under /uploads

    @field_validator("image_url", mode="before")
    @classmethod
    def _only_web_addresses(cls, v):
        """A bad address is left out, never a reason to refuse the call for help."""
        ok = isinstance(v, str) and len(v) <= 500 and v.lower().startswith(("http://", "https://"))
        return v if ok else None


class LivePhotoOut(BaseModel):
    frames_saved: int         # damaged frames are left out


class DeviceTripProgressIn(_GpsFix):
    trip_id: int
    progress: int = Field(ge=0, le=100)
    eta_minutes: int | None = Field(None, ge=0)
    status: TripStatus | None = None


class DeviceMessageIn(BaseModel):
    content: str = Field(min_length=1, max_length=2000)


class ChatAIRequest(_GpsFix):
    """A spoken question from the glasses, as text, with an optional camera picture."""
    message: str = Field(min_length=1, max_length=2000)
    image_base64: str | None = Field(None, max_length=8_000_000)
    location: str | None = Field(None, max_length=100)   # place name, if the glasses know it


class ChatAIResponse(BaseModel):
    reply: str                     # what the glasses read aloud


class SpeakRequest(BaseModel):
    text: str = Field(min_length=1, max_length=2000)

    _s = field_validator("text", mode="before")(_strip)


class WalkingIn(BaseModel):
    on: bool
    minutes: int = Field(15, ge=1, le=60)


class ListenResponse(BaseModel):
    text: str                      # "" when nothing was said


# ---------------------------------------------------------------- phone notifications

class NewMessageOut(BaseModel):
    """A message from someone's glasses, and the chat screen it belongs to."""
    id: int
    person_name: str
    content: str
    chat_kind: Literal["person", "trip", "alert"]
    chat_target_id: int


class NotificationsOut(BaseModel):
    last_alert_id: int             # send these back next time as after_alert / after_message
    last_message_id: int
    open_alert_ids: list[int]      # the phone stops ringing for any alert that isn't here
    alerts: list[AlertOut]
    messages: list[NewMessageOut]
