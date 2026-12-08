"""
The eyeglass voice assistant.

The glasses send what the wearer said (speech already turned into text), optionally with a
camera picture and a GPS fix, and read the reply aloud. They identify themselves like the
other device endpoints: the code printed on them, plus X-Device-Key when DEVICE_API_KEY is set.
"""
import logging
from datetime import datetime, timezone

from fastapi import APIRouter, Depends, HTTPException
from sqlalchemy.orm import Session

from app import ai, schemas
from app.database import get_db
from app.models import PersonDevice
from app.routers.devices import _record_fix, paired_device
from app.utils import AIUnavailable

log = logging.getLogger(__name__)

router = APIRouter(prefix="/api/ai_conversations", tags=["ai assistant (glasses)"])


@router.post("/{device_code}/chat", response_model=schemas.ChatAIResponse)
def chat_with_assistant(data: schemas.ChatAIRequest, device: PersonDevice = Depends(paired_device),
                        db: Session = Depends(get_db)):
    # The glasses are clearly on: note where they are before answering.
    now = datetime.now(timezone.utc)
    _record_fix(device, data, now)
    if data.location:
        device.last_location = data.location
    device.last_seen_at = now
    device.status = "online"
    db.commit()

    try:
        reply = ai.chat(device.person.full_name, device.id, data.message.strip(), data.image_base64)
    except AIUnavailable as exc:
        raise HTTPException(status_code=503, detail=f"The assistant isn't set up: {exc}")
    except Exception:
        log.exception("Assistant failed for device %s", device.id)
        raise HTTPException(status_code=502, detail="The assistant couldn't answer right now. Please try again.")
    return schemas.ChatAIResponse(reply=reply)


@router.delete("/{device_code}/chat", status_code=204)
def reset_assistant(device: PersonDevice = Depends(paired_device)):
    """Forget the conversation so far (e.g. when the glasses are switched off)."""
    ai.forget(device.id)
