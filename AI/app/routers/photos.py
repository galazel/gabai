"""The pictures of an emergency, only for the guardians of that person."""
import re

from fastapi import APIRouter, Depends, HTTPException
from fastapi.responses import FileResponse
from sqlalchemy import or_
from sqlalchemy.orm import Session

from app.database import get_db
from app.deps import get_current_user, user_person_ids
from app.models import EmergencyAlert, User
from app.routers import devices

router = APIRouter(prefix="/uploads/alerts", tags=["alerts"])

_NAME = re.compile(r"[0-9a-f]{32}\.(png|jpg)")     # what devices._store makes: nothing else is a picture of ours


@router.get("/{name}", response_class=FileResponse)
def get_photo(name: str, user: User = Depends(get_current_user), db: Session = Depends(get_db)):
    file = devices.UPLOAD_DIR / "alerts" / name
    # The same answer for "not yours" and "doesn't exist", so nobody can find out which pictures there are.
    if not _NAME.fullmatch(name) or not _is_theirs(db, user, name) or not file.is_file():
        raise HTTPException(status_code=404, detail="Photo not found")
    return FileResponse(file, headers={"Cache-Control": "private, no-store", "X-Content-Type-Options": "nosniff"})


def _is_theirs(db: Session, user: User, name: str) -> bool:
    return db.query(EmergencyAlert.id).filter(
        EmergencyAlert.person_id.in_(user_person_ids(db, user)),
        or_(EmergencyAlert.image_url == f"/uploads/alerts/{name}", EmergencyAlert.live_photo.contains(name)),
    ).first() is not None
