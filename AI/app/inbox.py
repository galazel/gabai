"""
What the glasses should tell the wearer without being asked: new messages from guardians and
reminders that are due. Also the wearer's replies.

A guardian's message goes through two steps: announced ("You have one message from Maria. Do
you want me to read it?"), then heard, once the assistant has read it out.
"""
import os
from collections import Counter
from datetime import datetime, timedelta, timezone
from zoneinfo import ZoneInfo

from sqlalchemy.orm import Session

from app.deps import _aware, get_or_create_conversation
from app.models import Conversation, Message, Person, Reminder
from app.phrases import t, weekday_and_month

LOCAL_TZ = ZoneInfo(os.getenv("LOCAL_TIMEZONE", "Asia/Manila"))
REPLY_WINDOW = timedelta(hours=1)     # a reply goes to the thread of a message heard this recently
LATE_AFTER = timedelta(minutes=10)    # e.g. the glasses were off when the reminder was due


def now_utc() -> datetime:
    return datetime.now(timezone.utc)


def spoken_time(moment: datetime, language: str = "en") -> str:
    """"8:00 AM", "yesterday at 8:00 AM" or "Friday, December 25 at 8:00 AM", in local time."""
    local, today = _aware(moment).astimezone(LOCAL_TZ), datetime.now(LOCAL_TZ).date()
    clock = local.strftime("%I:%M %p").lstrip("0")
    if local.date() == today:
        return clock
    if local.date() == today + timedelta(days=1):
        return t("tomorrow at {clock}", language, clock=clock)
    if local.date() == today - timedelta(days=1):
        return t("yesterday at {clock}", language, clock=clock)
    weekday, month = weekday_and_month(local, language)
    return t("{weekday}, {month} {day} at {clock}", language, weekday=weekday, month=month, day=local.day, clock=clock)


# ---------------------------------------------------------------- messages

def waiting_messages(db: Session, person_id: int) -> list[Message]:
    """Messages from guardians that haven't been read aloud yet, oldest first."""
    return (
        db.query(Message).join(Conversation)
        .filter(Conversation.person_id == person_id, Message.sender_id.isnot(None), Message.heard_at.is_(None))
        .order_by(Message.id).all()
    )


def _sender(message: Message, language: str = "en") -> str:
    return message.sender.name if message.sender else t("your guardian", language)


def describe_waiting(messages: list[Message], language: str = "en") -> str:
    """"one message from Maria", or "3 messages, 2 from Maria and one from Jose"."""
    counts = Counter(_sender(m, language) for m in messages)
    total = t("one message", language) if len(messages) == 1 else t("{count} messages", language, count=len(messages))
    if len(counts) == 1:
        return t("{messages} from {name}", language, messages=total, name=next(iter(counts)))
    each = [t("{count} from {name}", language, count=t("one", language) if n == 1 else n, name=name) for name, n in counts.items()]
    return f"{total}, {', '.join(each[:-1])} {t('and', language)} {each[-1]}"


def read_waiting(db: Session, person_id: int) -> list[tuple[int, str, str, datetime]]:
    """Take every waiting message (id, sender, text, time) and mark it heard."""
    messages = waiting_messages(db, person_id)
    now = now_utc()
    taken = [(m.id, _sender(m), m.content, _aware(m.created_at)) for m in messages]
    for m in messages:
        m.heard_at = now
        m.announced_at = m.announced_at or now
    db.commit()
    return taken


def heard_messages(db: Session, person_id: int, count: int) -> list[tuple[str, str, datetime]]:
    """The last messages from guardians that were already read aloud (sender, text, time), oldest first."""
    messages = (
        db.query(Message).join(Conversation)
        .filter(Conversation.person_id == person_id, Message.sender_id.isnot(None), Message.heard_at.isnot(None))
        .order_by(Message.id.desc()).limit(count).all()
    )
    return [(_sender(m), m.content, _aware(m.created_at)) for m in reversed(messages)]


def mark_unheard(db: Session, message_ids: list[int]) -> None:
    """The reply that would have read these out never reached the wearer."""
    db.query(Message).filter(Message.id.in_(message_ids)).update({"heard_at": None})
    db.commit()


def send_to_guardian(db: Session, person_id: int, text: str) -> Message:
    """Post the wearer's message where the guardian will look: the thread they last wrote in."""
    last = (
        db.query(Message).join(Conversation)
        .filter(Conversation.person_id == person_id, Message.sender_id.isnot(None),
                Message.heard_at >= now_utc() - REPLY_WINDOW)
        .order_by(Message.id.desc()).first()
    )
    conversation = last.conversation if last else get_or_create_conversation(db, "person", person_id)
    message = Message(conversation_id=conversation.id, sender_id=None, content=text.strip())
    db.add(message)
    db.commit()
    return message


# ---------------------------------------------------------------- reminders

def upcoming_reminders(db: Session, person_id: int) -> list[Reminder]:
    return (db.query(Reminder).filter(Reminder.person_id == person_id, Reminder.done.is_(False))
            .order_by(Reminder.due_at).all())


def _finish(reminder: Reminder, now: datetime) -> None:
    if reminder.repeat != "daily":
        reminder.done = True
        return
    due = _aware(reminder.due_at)
    while due <= now:
        due += timedelta(days=1)
    reminder.due_at = due


# ---------------------------------------------------------------- announcements

def next_announcement(db: Session, person_id: int) -> str | None:
    """What to say right now, or None. Each message and reminder is announced once."""
    now, language = now_utc(), db.get(Person, person_id).language
    parts = []
    due = [r for r in upcoming_reminders(db, person_id) if _aware(r.due_at) <= now]
    for reminder in due:
        late = now - _aware(reminder.due_at) > LATE_AFTER
        parts.append(t("Reminder for {time}: {text}." if late else "Reminder: {text}.", language,
                       time=spoken_time(reminder.due_at, language), text=reminder.text))
        _finish(reminder, now)

    waiting = waiting_messages(db, person_id)
    if any(m.announced_at is None for m in waiting):
        them = "it" if len(waiting) == 1 else "them"
        parts.append(t(f"You have {{what}}. Do you want me to read {them}?", language, what=describe_waiting(waiting, language)))
        for m in waiting:
            m.announced_at = m.announced_at or now
    if not parts:
        return None
    db.commit()
    return " ".join(parts)
