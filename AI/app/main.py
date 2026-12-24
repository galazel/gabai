import logging
import os

from fastapi import FastAPI, Depends, HTTPException, Request
from pydantic import BaseModel, EmailStr
from sqlalchemy.exc import IntegrityError
from sqlalchemy.orm import Session
from sqlalchemy import inspect, text

from app import auth, login_limit
from app.database import engine, Base, get_db
from app.deps import email_taken_message, find_user_by_email, normalize_email
from app.models import User
from app.routers import ai_conversations, alerts, conversations, devices, notifications, persons, photos, trips, users

# Create any missing tables (users, persons, user_persons, person_devices, planned_trips,
# emergency_alerts, conversations, messages). Existing tables and data are left alone.
Base.metadata.create_all(bind=engine)
# Columns added after the first release: add them to existing databases.
_NEW_COLUMNS = {
    "users": {"phone": "VARCHAR", "language": "VARCHAR(3) DEFAULT 'en' NOT NULL",
              "token_version": "INTEGER DEFAULT 0 NOT NULL"},
    "persons": {"home_latitude": "FLOAT", "home_longitude": "FLOAT", "language": "VARCHAR(3) DEFAULT 'en' NOT NULL"},
    "person_devices": {"latitude": "FLOAT", "longitude": "FLOAT",
                       "location_updated_at": "TIMESTAMP WITH TIME ZONE", "volume": "INTEGER",
                       "walking_until": "TIMESTAMP WITH TIME ZONE"},
    "messages": {"heard_at": "TIMESTAMP WITH TIME ZONE", "announced_at": "TIMESTAMP WITH TIME ZONE"},
    "emergency_alerts": {"latitude": "FLOAT", "longitude": "FLOAT", "live_photo": "TEXT",
                         "ai_explanation": "TEXT"},
    "planned_trips": {"started_at": "TIMESTAMP WITH TIME ZONE", "arrived_at": "TIMESTAMP WITH TIME ZONE",
                      "duration_seconds": "INTEGER",
                      "start_latitude": "FLOAT", "start_longitude": "FLOAT",
                      "end_latitude": "FLOAT", "end_longitude": "FLOAT",
                      "destination_latitude": "FLOAT", "destination_longitude": "FLOAT"},
}
for _table, _columns in _NEW_COLUMNS.items():
    _existing = {column["name"] for column in inspect(engine).get_columns(_table)}
    for _name, _type in _columns.items():
        if _name not in _existing:
            with engine.begin() as connection:
                connection.execute(text(f"ALTER TABLE {_table} ADD COLUMN {_name} {_type}"))
                if _name == "heard_at":   # don't read years of old messages aloud
                    connection.execute(text("UPDATE messages SET heard_at = created_at"))

# One account per email whatever the capitalisation; the database enforces it so two sign-ups
# racing each other can't both get through. Skipped (with a warning) if old duplicates exist.
try:
    with engine.begin() as connection:
        connection.execute(text("CREATE UNIQUE INDEX IF NOT EXISTS uq_users_email_lower ON users (lower(email))"))
except Exception as exc:  # e.g. existing rows that differ only by case
    print(f"WARNING: could not add the case-insensitive email index: {exc}")

app = FastAPI(title="GABAI API")
app.add_middleware(login_limit.SmallSignInRequests)

for r in (users.router, persons.router, trips.router, alerts.router, conversations.router, devices.router,
          ai_conversations.router, notifications.router, photos.router):
    app.include_router(r)

if not os.getenv("DEVICE_API_KEY"):
    logging.getLogger("uvicorn.error").warning(
        "DEVICE_API_KEY is not set in AI/.env: anyone on the network who knows a glasses code can act as those glasses")

# Request Schemas
class RegisterRequest(BaseModel):
    name: str
    email: EmailStr
    password: str
    phone: str | None = None

class LoginRequest(BaseModel):
    email: EmailStr
    password: str

class GoogleAuthRequest(BaseModel):
    idToken: str
    phone: str | None = None

@app.post("/api/auth/register")
def register(data: RegisterRequest, request: Request, db: Session = Depends(get_db)):
    email = normalize_email(data.email)
    existing = find_user_by_email(db, email)
    if existing:
        raise HTTPException(status_code=409, detail=email_taken_message(existing))
    auth.check_new_password(data.password)
    if not auth.is_plain_text(data.name + (data.phone or "")):
        raise HTTPException(status_code=422, detail="That name can't be used")
    address = request.client.host if request.client else ""
    if not login_limit.may_register(address):
        raise HTTPException(status_code=429, detail="Too many new accounts. Wait 15 minutes, then try again.")

    new_user = User(
        name=data.name.strip(),
        email=email,
        phone=data.phone,
        hashed_password=auth.hash_password(data.password),
        auth_provider="LOCAL"
    )
    db.add(new_user)
    try:
        db.flush()
        token = auth.create_access_token(new_user)   # before the commit, as in update_profile
        db.commit()
    except IntegrityError:  # the same email signed up a moment ago
        db.rollback()
        raise HTTPException(status_code=409, detail="An account with this email already exists. Sign in instead.")
    return {"access_token": token, "email": new_user.email, "name": new_user.name}

@app.post("/api/auth/login")
def login(data: LoginRequest, request: Request, db: Session = Depends(get_db)):
    email = normalize_email(data.email)
    address = request.client.host if request.client else ""
    wait = login_limit.start(email, address)
    if wait is not None:
        raise HTTPException(status_code=429, detail="Too many wrong passwords. Wait 15 minutes, then try again.",
                            headers={"Retry-After": str(int(wait) + 1)})
    user = find_user_by_email(db, email)
    if user and user.auth_provider == "GOOGLE":
        raise HTTPException(status_code=401, detail="This account signs in with Google. Tap Continue with Google.")
    if not user or not user.hashed_password or not auth.verify_password(data.password, user.hashed_password):
        raise HTTPException(status_code=401, detail="Invalid email or password")
    login_limit.succeeded(email, address)

    token = auth.create_access_token(user)
    return {"access_token": token, "email": user.email, "name": user.name}

def _give_to_google_owner(user: User, email: str) -> bool:
    """
    The first Google sign-in to an account made with a password. Nobody checked that whoever chose
    that password owns the email; Google did. So the password and every earlier sign-in end here.
    """
    if user.auth_provider == "GOOGLE":   # a second tap was faster
        return False
    if normalize_email(user.email) != email:   # its email was changed a moment ago
        raise HTTPException(status_code=409, detail="Please try again")
    user.auth_provider = "GOOGLE"
    user.hashed_password = None
    user.token_version += 1
    return True


@app.post("/api/auth/google")
def google_login(data: GoogleAuthRequest, db: Session = Depends(get_db)):
    google_info = auth.verify_google_token(data.idToken)
    email = normalize_email(google_info["email"])
    name = google_info.get("name", "Google User")

    user = find_user_by_email(db, email)
    password_removed = False
    if user and user.auth_provider != "GOOGLE":
        db.refresh(user, with_for_update=True)
        password_removed = _give_to_google_owner(user, email)
        db.commit()
    if not user:
        user = User(name=name, email=email, phone=data.phone, auth_provider="GOOGLE")
        db.add(user)
        db.commit()
        db.refresh(user)
    elif data.phone and not user.phone:
        user.phone = data.phone
        db.commit()

    token = auth.create_access_token(user)
    return {"access_token": token, "email": user.email, "name": user.name, "password_removed": password_removed}

@app.get("/")
def sample():
    return "hello world"
