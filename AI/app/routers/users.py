"""The signed-in guardian's own account."""
from fastapi import APIRouter, Depends, HTTPException
from sqlalchemy.exc import IntegrityError
from sqlalchemy.orm import Session

from app import auth, schemas
from app.database import get_db
from app.deps import find_user_by_email, get_current_user, normalize_email
from app.models import User

router = APIRouter(prefix="/api/user", tags=["user"])


def _profile(user: User) -> dict:
    return {"id": user.id, "email": user.email, "name": user.name, "phone": user.phone,
            "provider": user.auth_provider, "language": user.language}


@router.get("/profile", response_model=schemas.ProfileOut)
def get_profile(user: User = Depends(get_current_user)):
    return _profile(user)


@router.patch("/profile", response_model=schemas.ProfileUpdateOut)
def update_profile(data: schemas.ProfileUpdate, user: User = Depends(get_current_user),
                   db: Session = Depends(get_db), payload: dict = Depends(auth.token_payload)):
    # Wait for a Google sign-in that is taking over this account right now, and then look again.
    db.refresh(user, with_for_update=True)
    if payload.get("ver", 0) != user.token_version:
        raise HTTPException(status_code=401, detail="Sign in again")
    if data.email is not None and normalize_email(data.email) != normalize_email(user.email):
        if user.auth_provider == "GOOGLE":
            raise HTTPException(status_code=400, detail="Google accounts can't change their email here")
        other = find_user_by_email(db, data.email)
        if other is not None and other.id != user.id:
            raise HTTPException(status_code=409, detail="That email is already used by another account")
        user.email = normalize_email(data.email)
    if data.name is not None:
        user.name = data.name
    if data.phone is not None:
        user.phone = data.phone or None
    if data.language is not None:
        user.language = data.language
    if data.new_password is not None:
        if user.auth_provider == "GOOGLE":
            raise HTTPException(status_code=400, detail="Google accounts sign in with Google, not a password")
        auth.check_new_password(data.new_password)
        user.hashed_password = auth.hash_password(data.new_password)
    # Made before the commit: afterwards a Google sign-in may take the account over, and this token must end with it.
    token = auth.create_access_token(user)
    try:
        db.commit()
    except IntegrityError:  # someone took the email between our check and the save
        db.rollback()
        raise HTTPException(status_code=409, detail="That email is already used by another account")
    db.refresh(user)
    return {**_profile(user), "access_token": token}
