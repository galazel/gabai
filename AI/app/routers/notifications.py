"""What the guardian's phone should notify about: new alerts and new messages from the glasses."""
from fastapi import APIRouter, Depends, Query, Response
from sqlalchemy import func
from sqlalchemy.orm import Session

from app import auth, schemas
from app.database import get_db
from app.deps import alert_out, get_current_user, user_person_ids
from app.models import Conversation, EmergencyAlert, Message, Person, User

router = APIRouter(prefix="/api/notifications", tags=["notifications"])


@router.get("", response_model=schemas.NotificationsOut)
def new_notifications(
    response: Response,
    after_alert: int | None = Query(None),
    after_message: int | None = Query(None),
    user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
    payload: dict = Depends(auth.token_payload),
):
    """
    Polled by the app. The first call (nothing sent) only returns where to start from.
    An X-New-Token header replaces the app's token before the old one expires.
    """
    new_token = auth.renewed_token(user, payload)
    if new_token:
        response.headers["X-New-Token"] = new_token
    ids = user_person_ids(db, user)
    alerts = db.query(EmergencyAlert).filter(EmergencyAlert.person_id.in_(ids))
    messages = (db.query(Message, Conversation, Person.full_name)
                .join(Conversation, Message.conversation_id == Conversation.id)
                .join(Person, Conversation.person_id == Person.id)
                .filter(Conversation.person_id.in_(ids), Message.sender_id.is_(None)))

    new_alerts = [] if after_alert is None else (
        alerts.filter(EmergencyAlert.id > after_alert).order_by(EmergencyAlert.id).limit(20).all())
    new_messages = [] if after_message is None else (
        messages.filter(Message.id > after_message).order_by(Message.id).limit(20).all())

    if after_alert is None:
        after_alert = alerts.with_entities(func.max(EmergencyAlert.id)).scalar() or 0
    if after_message is None:
        after_message = messages.with_entities(func.max(Message.id)).scalar() or 0

    def chat(conversation: Conversation) -> dict:
        if conversation.type == "trip":
            return {"chat_kind": "trip", "chat_target_id": conversation.planned_trip_id}
        if conversation.type == "emergency":
            return {"chat_kind": "alert", "chat_target_id": conversation.alert_id}
        return {"chat_kind": "person", "chat_target_id": conversation.person_id}

    return schemas.NotificationsOut(
        last_alert_id=new_alerts[-1].id if new_alerts else after_alert,
        last_message_id=new_messages[-1][0].id if new_messages else after_message,
        open_alert_ids=[i for (i,) in alerts.filter(EmergencyAlert.status == "active").with_entities(EmergencyAlert.id)],
        alerts=[alert_out(a) for a in new_alerts],
        messages=[schemas.NewMessageOut(id=m.id, person_name=name, content=m.content, **chat(c))
                  for m, c, name in new_messages],
    )
