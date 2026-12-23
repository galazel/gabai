from fastapi import FastAPI, Depends, HTTPException
from fastapi.staticfiles import StaticFiles
from pydantic import BaseModel, EmailStr
from sqlalchemy.exc import IntegrityError
from sqlalchemy.orm import Session
from sqlalchemy import inspect, text

from app import auth
from app.database import engine, Base, get_db
from app.deps import email_taken_message, find_user_by_email, normalize_email
from app.models import User
from app.routers import ai_conversations, alerts, conversations, devices, notifications, persons, trips, users

# Create any missing tables (users, persons, user_persons, person_devices, planned_trips,
# emergency_alerts, conversations, messages). Existing tables and data are left alone.
Base.metadata.create_all(bind=engine)
# Columns added after the first release: add them to existing databases.
_NEW_COLUMNS = {
    "users": {"phone": "VARCHAR", "language": "VARCHAR(3) DEFAULT 'en' NOT NULL"},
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

for r in (users.router, persons.router, trips.router, alerts.router, conversations.router, devices.router,
          ai_conversations.router, notifications.router):
    app.include_router(r)

# Photos sent by the glasses with an alert are stored here and served at /uploads/...
devices.UPLOAD_DIR.mkdir(parents=True, exist_ok=True)
app.mount("/uploads", StaticFiles(directory=devices.UPLOAD_DIR), name="uploads")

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
def register(data: RegisterRequest, db: Session = Depends(get_db)):
    email = normalize_email(data.email)
    existing = find_user_by_email(db, email)
    if existing:
        raise HTTPException(status_code=409, detail=email_taken_message(existing))

    new_user = User(
        name=data.name.strip(),
        email=email,
        phone=data.phone,
        hashed_password=auth.hash_password(data.password),
        auth_provider="LOCAL"
    )
    db.add(new_user)
    try:
        db.commit()
    except IntegrityError:  # the same email signed up a moment ago
        db.rollback()
        raise HTTPException(status_code=409, detail="An account with this email already exists. Sign in instead.")
    db.refresh(new_user)

    token = auth.create_access_token(new_user.email)
    return {"access_token": token, "email": new_user.email, "name": new_user.name}

@app.post("/api/auth/login")
def login(data: LoginRequest, db: Session = Depends(get_db)):
    user = find_user_by_email(db, data.email)
    if not user or not user.hashed_password or not auth.verify_password(data.password, user.hashed_password):
        raise HTTPException(status_code=401, detail="Invalid email or password")

    token = auth.create_access_token(user.email)
    return {"access_token": token, "email": user.email, "name": user.name}

@app.post("/api/auth/google")
def google_login(data: GoogleAuthRequest, db: Session = Depends(get_db)):
    google_info = auth.verify_google_token(data.idToken)
    email = normalize_email(google_info["email"])
    name = google_info.get("name", "Google User")

    user = find_user_by_email(db, email)
    if not user:
        user = User(name=name, email=email, phone=data.phone, auth_provider="GOOGLE")
        db.add(user)
        db.commit()
        db.refresh(user)
    elif data.phone and not user.phone:
        user.phone = data.phone
        db.commit()

    token = auth.create_access_token(user.email)
    return {"access_token": token, "email": user.email, "name": user.name}

@app.get("/")
def sample():
    return "hello world"
