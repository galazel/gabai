"""Reading and sending messages in a conversation."""
from fastapi import APIRouter, Depends, Query
from sqlalchemy.orm import Session

from app import schemas
from app.database import get_db
from app.deps import conversation_for_user, get_current_user, message_out
from app.models import Message, Person, User

router = APIRouter(prefix="/api/conversations", tags=["conversations"])


@router.get("/{conversation_id}/messages", response_model=list[schemas.MessageOut])
def list_messages(
    conversation_id: int,
    after_id: int | None = Query(None, description="Only return messages newer than this id (for polling)"),
    user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
):
    conv = conversation_for_user(db, user, conversation_id)
    person = db.get(Person, conv.person_id)
    q = db.query(Message).filter(Message.conversation_id == conv.id)
    if after_id is not None:
        q = q.filter(Message.id > after_id)
    messages = q.order_by(Message.id).all()

    # Anything not sent by this guardian is now read.
    unread = [m for m in messages if not m.is_read and m.sender_id != user.id]
    if unread:
        for m in unread:
            m.is_read = True
        db.commit()

    return [message_out(m, user, person) for m in messages]


@router.post("/{conversation_id}/messages", response_model=schemas.MessageOut, status_code=201)
def send_message(conversation_id: int, data: schemas.MessageIn,
                 user: User = Depends(get_current_user), db: Session = Depends(get_db)):
    conv = conversation_for_user(db, user, conversation_id)
    msg = Message(conversation_id=conv.id, sender_id=user.id, content=data.content)
    db.add(msg)
    db.commit()
    db.refresh(msg)
    return message_out(msg, user, db.get(Person, conv.person_id))
