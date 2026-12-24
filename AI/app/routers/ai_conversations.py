"""
The eyeglass voice assistant.

The glasses record what the wearer says while the button is held, take a picture, and send both
to /voice. The answer is a WAV to play. While idle they ask /announcement every few seconds for
anything to say by themselves (new messages, reminders). In walking mode they also send a
picture to /look every few seconds and play the warnings.

They identify themselves like the other device endpoints: the code printed on them, plus
X-Device-Key when DEVICE_API_KEY is set.
"""
import base64
import logging
import threading
from datetime import datetime, timezone
from urllib.parse import quote

from fastapi import APIRouter, Depends, File, Form, HTTPException, Response, UploadFile
from pydantic import ValidationError
from sqlalchemy.orm import Session

from app import ai, guardrails, inbox, schemas, speech, walking
from app.database import get_db
from app.models import PersonDevice
from app.phrases import t
from app.routers.devices import MAX_IMAGE_BYTES, NORMAL_VOLUME, _record_fix, paired_device, read_frames
from app.utils import AIUnavailable

log = logging.getLogger(__name__)

router = APIRouter(prefix="/api/ai_conversations", tags=["ai assistant (glasses)"])

MAX_AUDIO_BYTES = 5 * 1024 * 1024     # over two minutes at 16 kHz
CHECK_SECONDS, IDLE_CHECK_SECONDS = 5, 15     # how often the glasses should ask /announcement
DESCRIBE = "Describe what is in front of me."
NOT_HEARD = "I didn't hear you. Hold the button while you speak, then let go."
NOT_WORKING = "I can't answer right now. Please try again in a moment. If you need help, say: alert my guardian. Or press the emergency button."
NOT_SET_UP = "The assistant is not available right now. If you need help, say: alert my guardian. Or press the emergency button."

_last_said: dict[int, bytes] = {}     # for the repeat button
_last_said_lock = threading.Lock()


def _check_in(db: Session, device: PersonDevice, fix: schemas._GpsFix | None = None, location: str | None = None,
              battery_level: int | None = None) -> None:
    """The glasses are clearly on: note that, and where they are."""
    now = datetime.now(timezone.utc)
    if fix is not None:
        _record_fix(device, fix, now, location=location)
    if battery_level is not None:
        device.battery_level = battery_level
    device.last_seen_at = now
    device.status = "online"
    db.commit()


def _spoken(db: Session, device_id: int, text: str, fast: bool = False, **headers: str) -> Response:
    """Text as a WAV for the glasses, in their language, with the words and the volume in the headers."""
    language = ai.language_of(device_id)
    text = t(text, language)
    try:
        audio = speech.speak_fast(text, language) if fast else speech.speak(text)
    except (speech.SpeechError, AIUnavailable) as exc:
        log.error("Nothing could read the reply aloud: %s", exc)
        raise HTTPException(status_code=502, detail="The reply couldn't be turned into speech")
    with _last_said_lock:
        _last_said[device_id] = audio
    return _audio(db, device_id, audio, X_Reply=text, **headers)


def _audio(db: Session, device_id: int, audio: bytes, **headers: str) -> Response:
    db.expire_all()      # a tool may just have changed the volume
    device = db.get(PersonDevice, device_id)
    volume = device.volume
    # Header values must be plain ASCII, so the words are percent-encoded.
    extra = {name.replace("_", "-"): quote(value) for name, value in headers.items() if value}
    return Response(audio, media_type="audio/wav",
                    headers={"X-Volume": str(NORMAL_VOLUME if volume is None else volume), **_walking(device), **extra})


def _walking(device: PersonDevice) -> dict[str, str]:
    """Tells the glasses, in every reply, whether to send pictures to /look and how often."""
    return {"X-Walking": str(int(walking.is_on(device))), "X-Look-Seconds": str(walking.LOOK_SECONDS)}


def _read_upload(upload: UploadFile | None, limit: int, what: str) -> bytes | None:
    if upload is None:
        return None
    data = upload.file.read(limit + 1)
    if len(data) > limit:
        raise HTTPException(status_code=413, detail=f"The {what} is too large")
    return data or None


@router.post("/{device_code}/voice", response_class=Response,
             responses={200: {"content": {"audio/wav": {}}, "description": "The spoken reply"}})
def talk_to_assistant(
    audio: UploadFile | None = File(None, description="What the wearer said: WAV, or bare 16 kHz 16-bit mono PCM"),
    image: UploadFile | None = File(None, description="JPEG from the camera, taken when the button is pressed"),
    frames: list[UploadFile] = File([], description="Optional burst while the button was held, for an emergency's live photo"),
    latitude: float | None = Form(None),
    longitude: float | None = Form(None),
    location: str | None = Form(None, max_length=100),
    battery_level: int | None = Form(None, ge=0, le=100),
    device: PersonDevice = Depends(paired_device),
    db: Session = Depends(get_db),
):
    """
    One question, answered aloud. Send audio, a picture, or both; a picture alone is described.

    Always play the WAV that comes back: when something goes wrong it says so, and the
    X-Error header names the problem.
    """
    recording = _read_upload(audio, MAX_AUDIO_BYTES, "recording")
    picture = _read_upload(image, MAX_IMAGE_BYTES, "picture")
    burst = read_frames(frames)
    if picture is None and burst:
        picture = max(burst, key=len)      # the sharpest
    if recording is None and picture is None:
        raise HTTPException(status_code=422, detail="Send audio, image, or both")
    try:
        fix = schemas._GpsFix(latitude=latitude, longitude=longitude)
    except ValidationError:
        raise HTTPException(status_code=422, detail="latitude and longitude must be valid and sent together")
    device_id = device.id
    _check_in(db, device, fix, location, battery_level)

    heard, picture_base64 = DESCRIBE, base64.b64encode(picture).decode() if picture else None
    try:
        if recording is not None:
            try:
                heard = speech.transcribe(recording)[:2000]
            except (AIUnavailable, speech.SpeechError):
                # No words, no AI. This computer can still tell when someone calls for help.
                heard = speech.hear_help_offline(recording)
                if heard is None:
                    raise
                log.warning("Alert sent without the AI for device %s", device_id)
                say = guardrails.urgent_answer(heard) or guardrails.ALERT_SENT
                return _spoken(db, device_id, ai.alert_without_ai(device_id, heard, picture_base64, burst, say=say),
                               X_Transcript=heard)
            if not heard:
                return _spoken(db, device_id, NOT_HEARD, X_Error="nothing heard")
        reply = ai.chat(device_id, heard, picture_base64, burst)
    except AIUnavailable as exc:
        log.error("Assistant unavailable: %s", exc)
        return _spoken(db, device_id, NOT_SET_UP, X_Error=str(exc))
    except Exception as exc:
        log.exception("Assistant failed for device %s", device_id)
        return _spoken(db, device_id, NOT_WORKING, X_Error=type(exc).__name__)
    return _spoken(db, device_id, reply, X_Transcript=heard)


@router.get("/{device_code}/announcement", response_class=Response,
            responses={200: {"content": {"audio/wav": {}}, "description": "Something to say now"},
                       204: {"description": "Nothing to say"}})
def next_announcement(device: PersonDevice = Depends(paired_device), db: Session = Depends(get_db)):
    """
    Ask while nobody is speaking, as often as the X-Check-Seconds header says: less often once the
    wearer has been quiet for two minutes (X-Idle: 1). Asking never uses the AI, so silence costs
    no tokens. 204 means stay quiet; otherwise play the WAV,
    e.g. "You have one message from Maria. Do you want me to read it?" The wearer answers with
    the button, through /voice. This also counts as a check-in.
    """
    device_id, person_id = device.id, device.person_id
    _check_in(db, device)
    parts = [walking.ended_message(db, device), inbox.next_announcement(db, person_id)]
    text = " ".join(t(part, device.person.language) for part in parts if part)
    if not text:
        idle = ai.is_idle(device_id) and not walking.is_on(device)
        return Response(status_code=204, headers=_walking(device) | {
            "X-Idle": str(int(idle)), "X-Check-Seconds": str(IDLE_CHECK_SECONDS if idle else CHECK_SECONDS)})
    ai.note_announcement(device_id, text)
    return _spoken(db, device_id, text)


@router.post("/{device_code}/look", response_class=Response,
             responses={200: {"content": {"audio/wav": {}}, "description": "A warning: play it at once"},
                        204: {"description": "Nothing to say"}})
def look_ahead(image: UploadFile = File(description="JPEG from the camera, taken just now"),
               device: PersonDevice = Depends(paired_device), db: Session = Depends(get_db)):
    """
    Walking mode: check one picture for dangers. Send one every X-Look-Seconds while X-Walking is 1,
    the next only after this one is answered. 200 is a warning, or the news that the way can't be
    checked. 204 means stay quiet; it never means that the way is safe. When walking mode is off,
    the AI isn't used.
    """
    device_id = device.id
    _check_in(db, device)
    if not walking.is_on(device):
        ended = walking.ended_message(db, device)
        return _spoken(db, device_id, ended, fast=True) if ended else Response(status_code=204, headers=_walking(device))
    picture = _read_upload(image, MAX_IMAGE_BYTES, "picture")
    if picture is None:
        raise HTTPException(status_code=422, detail="The picture is empty")
    language = device.person.language
    db.rollback()        # give the database connection back while the AI looks
    try:
        text = walking.look(device_id, ai._image_block(base64.b64encode(picture).decode()), language)
    except AIUnavailable as exc:
        log.error("Walking mode turned off: %s", exc)
        walking.turn_off(db, device)
        return _spoken(db, device_id, walking.NOT_SET_UP, fast=True, X_Error=str(exc))
    db.expire_all()      # it may have been turned off while the AI was looking
    device = db.get(PersonDevice, device_id)
    if text is None or device.walking_until is None:
        return Response(status_code=204, headers=_walking(device))
    return _spoken(db, device_id, text, fast=True)


@router.get("/{device_code}/repeat", response_class=Response,
            responses={200: {"content": {"audio/wav": {}}, "description": "The last thing said"}})
def say_again(device: PersonDevice = Depends(paired_device), db: Session = Depends(get_db)):
    """For the repeat button."""
    with _last_said_lock:
        audio = _last_said.get(device.id)
    if audio is None:
        return _spoken(db, device.id, "I haven't said anything yet.")
    return _audio(db, device.id, audio)


# ---------------------------------------------------------------- one part at a time, for building the hardware

@router.post("/{device_code}/speak", response_class=Response,
             responses={200: {"content": {"audio/wav": {}}, "description": "The text read aloud"}})
def test_speaker(data: schemas.SpeakRequest, device: PersonDevice = Depends(paired_device),
                 db: Session = Depends(get_db)):
    """Speaker test: any text as a WAV."""
    return _spoken(db, device.id, data.text)


@router.post("/{device_code}/walking", status_code=204)
def set_walking_mode(data: schemas.WalkingIn, device: PersonDevice = Depends(paired_device),
                     db: Session = Depends(get_db)):
    """Walking mode test: turn it on or off without asking by voice."""
    if data.on:
        walking.turn_on(db, device, data.minutes)
    else:
        walking.turn_off(db, device)
    return Response(status_code=204, headers=_walking(device))


@router.post("/{device_code}/listen", response_model=schemas.ListenResponse)
def test_microphone(audio: UploadFile = File(), device: PersonDevice = Depends(paired_device)):
    """Microphone test: what was understood from a recording."""
    try:
        return schemas.ListenResponse(text=speech.transcribe(_read_upload(audio, MAX_AUDIO_BYTES, "recording") or b""))
    except AIUnavailable as exc:
        raise HTTPException(status_code=503, detail=str(exc))
    except speech.SpeechError as exc:
        raise HTTPException(status_code=502, detail=str(exc))


@router.post("/{device_code}/chat", response_model=schemas.ChatAIResponse)
def chat_with_assistant(data: schemas.ChatAIRequest, device: PersonDevice = Depends(paired_device),
                        db: Session = Depends(get_db)):
    """The same assistant with text in and text out."""
    device_id = device.id
    _check_in(db, device, data, data.location)
    try:
        reply = ai.chat(device_id, data.message.strip(), data.image_base64)
    except AIUnavailable as exc:
        raise HTTPException(status_code=503, detail=str(exc))
    except Exception:
        log.exception("Assistant failed for device %s", device_id)
        raise HTTPException(status_code=502, detail="The assistant couldn't answer right now. Please try again.")
    return schemas.ChatAIResponse(reply=t(reply, ai.language_of(device_id)))


@router.delete("/{device_code}/chat", status_code=204)
def reset_assistant(device: PersonDevice = Depends(paired_device)):
    """Forget the conversation so far (e.g. when the glasses are switched off)."""
    ai.forget(device.id)
