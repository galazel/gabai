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

def hash_password(password: str) -> str:
    return pwd_context.hash(password)

def verify_password(plain_password: str, hashed_password: str) -> bool:
    return pwd_context.verify(plain_password, hashed_password)

TOKEN_LIFE = timedelta(days=7)
RENEW_AFTER = timedelta(days=1)

def create_access_token(email: str) -> str:
    expire = datetime.now(timezone.utc) + TOKEN_LIFE
    return jwt.encode({"sub": email, "exp": expire}, JWT_SECRET, algorithm=JWT_ALGORITHM)

def get_current_user_email(credentials: HTTPAuthorizationCredentials = Depends(security)) -> str:
    try:
        payload = jwt.decode(credentials.credentials, JWT_SECRET, algorithms=[JWT_ALGORITHM])
        return payload["sub"]
    except jwt.PyJWTError:
        raise HTTPException(status_code=401, detail="Invalid or expired token")

def renewed_token(credentials: HTTPAuthorizationCredentials = Depends(security)) -> str | None:
    """
    A fresh token when this one is over a day old, else None. A phone that keeps watching for
    emergencies must not be signed out in the middle of the night.
    """
    try:
        payload = jwt.decode(credentials.credentials, JWT_SECRET, algorithms=[JWT_ALGORITHM])
    except jwt.PyJWTError:
        return None          # get_current_user refuses the request
    left = datetime.fromtimestamp(payload["exp"], timezone.utc) - datetime.now(timezone.utc)
    return create_access_token(payload["sub"]) if left < TOKEN_LIFE - RENEW_AFTER else None

def verify_google_token(token: str) -> dict:
    try:
        return id_token.verify_oauth2_token(
            token, google_requests.Request(), GOOGLE_WEB_CLIENT_ID
        )
    except ValueError:
        raise HTTPException(status_code=401, detail="Invalid Google ID token")
