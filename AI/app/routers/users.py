"""The signed-in guardian's own account."""
from fastapi import APIRouter, Depends, HTTPException
from sqlalchemy.orm import Session

from app import auth, schemas
from app.database import get_db
from app.deps import get_current_user
from app.models import User

router = APIRouter(prefix="/api/user", tags=["user"])


def _profile(user: User) -> dict:
    return {"id": user.id, "email": user.email, "name": user.name, "phone": user.phone,
            "provider": user.auth_provider}


@router.get("/profile", response_model=schemas.ProfileOut)
def get_profile(user: User = Depends(get_current_user)):
    return _profile(user)


@router.patch("/profile", response_model=schemas.ProfileUpdateOut)
def update_profile(data: schemas.ProfileUpdate, user: User = Depends(get_current_user),
                   db: Session = Depends(get_db)):
    if data.email is not None and data.email != user.email:
        if db.query(User).filter(User.email == data.email).first():
            raise HTTPException(status_code=409, detail="That email is already used by another account")
        if user.auth_provider == "GOOGLE":
            raise HTTPException(status_code=400, detail="Google accounts can't change their email here")
        user.email = data.email
    if data.name is not None:
        user.name = data.name
    if data.phone is not None:
        user.phone = data.phone or None
    if data.new_password is not None:
        if user.auth_provider == "GOOGLE":
            raise HTTPException(status_code=400, detail="Google accounts sign in with Google, not a password")
        user.hashed_password = auth.hash_password(data.new_password)
    db.commit()
    db.refresh(user)
    # Tokens carry the email, so issue a fresh one in case it changed.
    return {**_profile(user), "access_token": auth.create_access_token(user.email)}
