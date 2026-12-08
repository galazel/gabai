from fastapi import FastAPI, Depends, HTTPException
from fastapi.staticfiles import StaticFiles
from pydantic import BaseModel, EmailStr
from sqlalchemy.orm import Session
from sqlalchemy import inspect, text

from app import auth
from app.database import engine, Base, get_db
from app.models import User
from app.routers import alerts, conversations, devices, persons, trips, users

# Create any missing tables (users, persons, user_persons, person_devices, planned_trips,
# emergency_alerts, conversations, messages). Existing tables and data are left alone.
Base.metadata.create_all(bind=engine)
if "phone" not in {column["name"] for column in inspect(engine).get_columns("users")}:
    with engine.begin() as connection:
        connection.execute(text("ALTER TABLE users ADD COLUMN phone VARCHAR"))

app = FastAPI(title="GABAI API")

for r in (users.router, persons.router, trips.router, alerts.router, conversations.router, devices.router):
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
    if db.query(User).filter(User.email == data.email).first():
        raise HTTPException(status_code=400, detail="Email already registered")

    new_user = User(
        name=data.name,
        email=data.email,
        phone=data.phone,
        hashed_password=auth.hash_password(data.password),
        auth_provider="LOCAL"
    )
    db.add(new_user)
    db.commit()
    db.refresh(new_user)

    token = auth.create_access_token(new_user.email)
    return {"access_token": token, "email": new_user.email, "name": new_user.name}

@app.post("/api/auth/login")
def login(data: LoginRequest, db: Session = Depends(get_db)):
    user = db.query(User).filter(User.email == data.email).first()
    if not user or not user.hashed_password or not auth.verify_password(data.password, user.hashed_password):
        raise HTTPException(status_code=401, detail="Invalid email or password")

    token = auth.create_access_token(user.email)
    return {"access_token": token, "email": user.email, "name": user.name}

@app.post("/api/auth/google")
def google_login(data: GoogleAuthRequest, db: Session = Depends(get_db)):
    google_info = auth.verify_google_token(data.idToken)
    email = google_info["email"]
    name = google_info.get("name", "Google User")

    user = db.query(User).filter(User.email == email).first()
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
