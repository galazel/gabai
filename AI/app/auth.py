import os
from datetime import datetime, timedelta, timezone
from fastapi import Depends, HTTPException
from fastapi.security import HTTPBearer, HTTPAuthorizationCredentials
from passlib.context import CryptContext
from google.oauth2 import id_token
from google.auth.transport import requests as google_requests
import jwt,os
from dotenv import load_dotenv

load_dotenv()

JWT_SECRET = os.getenv("JWT_SECRET")
JWT_ALGORITHM = "HS256"
GOOGLE_WEB_CLIENT_ID = os.getenv("CLIENT_ID")

pwd_context = CryptContext(schemes=["bcrypt"], deprecated="auto")
security = HTTPBearer()

MIN_PASSWORD_LENGTH = 8
MAX_PASSWORD_BYTES = 72

def hash_password(password: str) -> str:
    return pwd_context.hash(password)

def is_plain_text(value: str) -> bool:
    """False for what neither bcrypt nor the database can take: null bytes and broken characters."""
    return "\0" not in value and not any("\ud800" <= c <= "\udfff" for c in value)

def verify_password(plain_password: str, hashed_password: str) -> bool:
    if not is_plain_text(plain_password) or len(plain_password.encode()) > MAX_PASSWORD_BYTES:
        return False         # bcrypt can't read these, so no account has such a password
    return pwd_context.verify(plain_password, hashed_password)

def check_new_password(password: str) -> None:
    """The same rules as in the app (Validators.kt), for whoever calls the server without it."""
    if len(password) < MIN_PASSWORD_LENGTH:
        problem = "Use at least 8 characters"
    elif not is_plain_text(password):
        problem = "Password can't contain that character"
    elif len(password.encode()) > MAX_PASSWORD_BYTES:
        problem = "That password is too long"
    elif any(c.isspace() for c in password):
        problem = "Password can't contain spaces"
    elif not any(c.isalpha() for c in password) or not any(c.isdigit() for c in password):
        problem = "Include at least one letter and one number"
    else:
        return
    raise HTTPException(status_code=422, detail=problem)

TOKEN_LIFE = timedelta(days=7)
RENEW_AFTER = timedelta(days=1)

def create_access_token(user) -> str:
    """
    The token names the account by its id ("uid"), not only by its email: an email can change,
    and can later belong to somebody else.
    """
    expire = datetime.now(timezone.utc) + TOKEN_LIFE
    return jwt.encode({"sub": user.email, "uid": user.id, "ver": user.token_version, "exp": expire}, JWT_SECRET, algorithm=JWT_ALGORITHM)

def token_payload(credentials: HTTPAuthorizationCredentials = Depends(security)) -> dict:
    try:
        return jwt.decode(credentials.credentials, JWT_SECRET, algorithms=[JWT_ALGORITHM],
                          options={"require": ["sub", "exp"]})
    except jwt.PyJWTError:
        raise HTTPException(status_code=401, detail="Invalid or expired token")

def renewed_token(user, payload: dict) -> str | None:
    """
    A fresh token when this one is over a day old, else None. A phone that keeps watching for
    emergencies must not be signed out in the middle of the night.
    """
    left = datetime.fromtimestamp(payload["exp"], timezone.utc) - datetime.now(timezone.utc)
    return create_access_token(user) if "uid" not in payload or left < TOKEN_LIFE - RENEW_AFTER else None

def verify_google_token(token: str) -> dict:
    try:
        info = id_token.verify_oauth2_token(
            token, google_requests.Request(), GOOGLE_WEB_CLIENT_ID
        )
    except ValueError:
        raise HTTPException(status_code=401, detail="Invalid Google ID token")
    if info.get("email_verified") is not True:   # Google itself doesn't know whose email it is
        raise HTTPException(status_code=401, detail="Confirm your email address with Google first")
    return info
