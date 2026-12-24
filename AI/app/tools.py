"""
Tools the eyeglass assistant can call.

The AI reads each tool's description (the docstring) to decide when to use it, so the
descriptions say exactly when to call the tool and what each argument means.

Everything here runs on the server; the glasses only send the wearer's voice, a camera picture
and (if they have GPS) their position with each question, and play the reply. `runtime` is
filled in by the agent and is never shown to the model.
"""
import logging
import threading
from dataclasses import dataclass, field
from datetime import datetime, timedelta
from typing import Literal

from fastapi import HTTPException
from langchain.tools import ToolRuntime, tool

from app import emergency, inbox, places, walking, whereabouts
from app.database import SessionLocal
from app.deps import _aware, trip_destination
from app.models import EmergencyAlert, PersonDevice, PlannedTrip, Reminder
from app.phrases import NAMES
from app.routers.devices import OLD_FIX, add_live_photo, create_alert

log = logging.getLogger(__name__)

SAME_ALERT = timedelta(minutes=2)       # don't raise the same emergency twice
MAX_MESSAGES = 3                        # sent to the guardian for one question
MAX_MESSAGE_LENGTH = 500
MAX_REMINDERS = 50
NO_PICTURE = ("No camera picture came with this question, so you cannot see anything. Ask the user to "
              "press the button and ask again. Do not guess.")

CAMERA_OFF = ("The camera is off, because it can't be used during an exam or for this. Tell the user that you can't look "
              "now. Do not guess what is there.")


@dataclass
class Glasses:
    """Who is asking, and what the glasses sent with the question."""
    device_id: int
    image_base64: str | None = None
    frames: list[bytes] = field(default_factory=list)            # burst taken while the button was held
    read_message_ids: list[int] = field(default_factory=list)   # handed out to be read in this reply
    done: set[str] = field(default_factory=set)                 # tools that really did something for this question
    messages_sent: list[str] = field(default_factory=list)
    sending: threading.Lock = field(default_factory=threading.Lock)   # tools asked for together run at the same time
    camera_off: bool = False      # the AI may not look: during an exam, for example. An emergency alert still has the picture.


Runtime = ToolRuntime[Glasses]


def _device(db, runtime: Runtime) -> PersonDevice:
    return db.get(PersonDevice, runtime.context.device_id)


def _look(runtime: Runtime, how: str) -> str:
    if runtime.context.camera_off:
        return CAMERA_OFF
    if not runtime.context.image_base64:
        return NO_PICTURE
    return f"The camera picture is attached to the user's message. Look at it now. {how}"


def _position(device: PersonDevice) -> tuple[float, float] | None:
    return (device.latitude, device.longitude) if device.latitude is not None else None


def _age(device: PersonDevice) -> str:
    """" (15 minutes ago)" when the position isn't fresh."""
    if device.location_updated_at is None:
        return ""
    old = inbox.now_utc() - _aware(device.location_updated_at)
    return f" (that was {round(old.total_seconds() / 60)} minutes ago)" if old > OLD_FIX else ""


NO_POSITION = "The glasses have not reported a GPS position, so the location is unknown. Tell the user that."


# ---------------------------------------------------------------- seeing

@tool(parse_docstring=True)
def take_picture(question: str, runtime: Runtime) -> str:
    """Look through the eyeglass camera at what is in front of the user.

    Call this when the user asks about anything they would need to see and no picture is
    attached to their message: what is in front of them, what an object is, the colour of
    something, matching clothes, finding a dropped item, who or what is nearby.

    Args:
        question: what the user wants to know about the picture, in their words,
            e.g. "what is in front of me" or "what colour is this shirt".
    """
    return _look(runtime, f"Answer: {question}")


@tool(parse_docstring=True)
def read_text(runtime: Runtime) -> str:
    """Read the printed or written text in front of the user using the eyeglass camera.

    Call this when the user asks to read something: a sign, label, menu, book page,
    medicine box, expiry date, bus or jeepney route sign, receipt, or screen.
    """
    return _look(runtime, "Read the text word for word, the most important part first. Say which parts are "
                          "blurred or cut off, and how to move so they can be read.")


@tool(parse_docstring=True)
def identify_money(runtime: Runtime) -> str:
    """Identify the banknote or coin the user is holding in front of the eyeglass camera.

    Call this when the user asks how much money they are holding or which bill/coin it is.
    """
    return _look(runtime, "Name each Philippine peso note or coin you can clearly see, then the total. If the number "
                          "on it isn't readable, say so and ask the user to hold it flat and closer; never guess.")


@tool(parse_docstring=True)
def detect_obstacles(runtime: Runtime) -> str:
    """Check the camera view for obstacles ahead and estimate how far away they are.

    Call this when the user asks if the way is clear, if something is in front of them,
    or before they start walking somewhere they are unsure of.
    """
    return _look(runtime, "List people, walls, furniture, doors, poles, steps, holes, vehicles and wet floors in the "
                          "walking path, nearest first, with direction and rough distance. Distances are estimates. "
                          "Never promise that the way or a road is safe; remind the user to check with their cane.")


@tool(parse_docstring=True)
def start_walking_mode(runtime: Runtime, minutes: int = walking.DEFAULT_MINUTES) -> str:
    """Start warning the user by itself about dangers ahead: holes, steps, vehicles, poles.

    Call this when the user asks to be warned or guided while walking, says they are going
    to walk, or says "start walking mode". Call it again to keep it on for longer.

    Args:
        minutes: how long to keep it on, from 1 to 60. Only change it if the user says how long.
    """
    with SessionLocal() as db:
        minutes = walking.turn_on(db, _device(db, runtime), minutes)
    return (f"Walking mode is on for {minutes} minutes. Tell the user that, and that warnings can come late or miss "
            "something, so they must keep using their cane.")


@tool(parse_docstring=True)
def stop_walking_mode(runtime: Runtime) -> str:
    """Stop the warnings about dangers ahead.

    Call this when the user says "stop walking mode", or that they have arrived or sat down
    while walking mode is on.
    """
    with SessionLocal() as db:
        device = _device(db, runtime)
        was_on = walking.is_on(device)
        walking.turn_off(db, device)
    return "Walking mode is off." if was_on else "Walking mode was already off."


# ---------------------------------------------------------------- location and trips

@tool(parse_docstring=True)
def get_current_location(runtime: Runtime) -> str:
    """Get where the user is right now from the eyeglass GPS (street or place name).

    Call this when the user asks where they are.
    """
    with SessionLocal() as db:
        device = _device(db, runtime)
        position = _position(device)
        if position is None:
            return NO_POSITION
        try:
            name = places.place_name(*position)
        except places.PlacesError:
            name = None
        if name:
            device.last_location = name     # the guardian sees the same name in the app
            db.commit()
            whereabouts.named(device.id, position)
        name = name or whereabouts.name_at(device, position)
        return f"{name}{_age(device)}" if name else "The position is known but its place name can't be looked up now."


@tool(parse_docstring=True)
def get_directions(destination: str, runtime: Runtime) -> str:
    """Get walking directions from the user's current location to a destination.

    Call this when the user asks how to get somewhere, which way to go, or how far a
    place is. If the user says "school" or "home", pass that word as the destination.

    Args:
        destination: the place to go to, e.g. "UCLM", "home", "Ibo Elementary School".
    """
    wanted = destination.strip().lower()
    with SessionLocal() as db:
        device = _device(db, runtime)
        start = _position(device)
        if start is None:
            return NO_POSITION
        person = device.person
        going_home = wanted in ("home", "my home", "house", "my house", "bahay", "balay")
        name, end = destination, None
        if going_home and person.home_latitude is not None:
            name, end = person.address, (person.home_latitude, person.home_longitude)
        # A place the guardian already planned a trip to is more exact than a search.
        trips = (db.query(PlannedTrip).filter(PlannedTrip.person_id == device.person_id)
                 .order_by(PlannedTrip.updated_at.desc()).all())
        for trip in trips if end is None else ():
            if wanted and (wanted in trip.location.lower() or wanted in trip.title.lower()):
                name, end = trip.location, trip_destination(db, trip)
                if end:
                    break
        try:
            if end is None:
                found = places.find_place(person.address if going_home else destination, near=start)
                if found is None:
                    return f"No place called {destination} was found on the map. Ask the user for the full name or street."
                name, *end = found
            route = places.walking_directions(start, tuple(end))
        except places.PlacesError:
            return "The map service can't be reached right now."
        if route is None:
            return f"There is no walking route to {name}."
        return (f"To {name}{_age(device)}: {route} These are approximate map directions: say that, and "
                "remind the user to rely on their cane and ask people nearby at crossings.")


# ---------------------------------------------------------------- guardian and safety

CALL_ME = "Please call me"


def _just_raised(db, device: PersonDevice, title: str) -> bool:
    """The same alert is still ringing. Once a guardian has taken it, asking again sends a new one."""
    return (db.query(EmergencyAlert)
            .filter(EmergencyAlert.person_id == device.person_id, EmergencyAlert.title == title,
                    EmergencyAlert.status == "active",
                    EmergencyAlert.created_at >= inbox.now_utc() - SAME_ALERT).first()) is not None


def raise_emergency(glasses: Glasses, reason: str, severity: str = "critical") -> bool:
    """Alert every guardian, with what the glasses saw. False if the same alert just went out."""
    reason = reason.strip()
    title = (reason[:1].upper() + reason[1:])[:100] or "Needs help"
    with SessionLocal() as db:
        device = db.get(PersonDevice, glasses.device_id)
        if _just_raised(db, device, title):
            glasses.done.add("send_emergency_alert")
            return False
        details = dict(description=f"{device.person.full_name} asked the glasses for help: {reason}", severity=severity)
        try:
            alert = create_alert(db, device, title, image_base64=glasses.image_base64, **details)
        except HTTPException:           # unusable picture: the alert matters more
            alert = create_alert(db, device, title, **details)
        db.commit()                     # the alert is out; pictures follow
        glasses.done.add("send_emergency_alert")
        try:
            add_live_photo(alert, glasses.frames)
            db.commit()
        except OSError:
            log.exception("Couldn't save the live photo of alert %s", alert.id)
        emergency.explain_later(alert.id)
    return True


@tool(parse_docstring=True)
def read_messages(runtime: Runtime) -> str:
    """Get the messages from the guardian (parent or carer) that the user hasn't heard yet.

    Call this when the user says yes after being told they have a message, or asks if there
    are new messages. Do not call it if the user says no. For messages they already heard,
    call read_old_messages instead.
    """
    with SessionLocal() as db:
        taken = inbox.read_waiting(db, _device(db, runtime).person_id)
    if not taken:
        return "There are no new messages."
    runtime.context.done.add("read_messages")
    runtime.context.read_message_ids.extend(message_id for message_id, *_ in taken)
    lines = [f'{sender} at {inbox.spoken_time(when)}: "{text}"' for _, sender, text, when in taken]
    return ("Read these to the user word for word, saying who each is from, then ask if they want to reply.\n"
            + "\n".join(lines))


@tool(parse_docstring=True)
def read_old_messages(runtime: Runtime, count: int = 5) -> str:
    """Get the last messages from the guardian (parent or carer) that the user has already heard.

    Call this when the user wants to hear an earlier message again or asks about one, e.g.
    "what did mom say earlier?" or "what time did she say?". It does not include new messages.

    Args:
        count: how many of the latest messages to look at, from 1 to 20. Use more to find an
            older one.
    """
    with SessionLocal() as db:
        found = inbox.heard_messages(db, _device(db, runtime).person_id, max(1, min(20, count)))
    if not found:
        return "There are no earlier messages."
    runtime.context.done.add("read_old_messages")
    lines = [f'{sender}, {inbox.spoken_time(when)}: "{text}"' for sender, text, when in found]
    return ("Earlier messages, oldest first. Tell the user only the ones they asked about, word for word, "
            "with who sent each and when.\n" + "\n".join(lines))


@tool(parse_docstring=True)
def message_back_the_guardian(message: str, runtime: Runtime) -> str:
    """Send a text message from the user to their guardian (parent or carer) in the Gabai app.

    Call this when the user asks to tell, message, answer or ask their guardian something,
    e.g. "tell mom I'm at school". If they only say they want to reply, ask what to say first.

    Args:
        message: the text to send, in the user's own words and written as the user speaking,
            e.g. "I'm at school".
    """
    message, sent = message.strip(), runtime.context.messages_sent
    if not message:
        return "Nothing was sent. Ask the user what to say."
    if len(message) > MAX_MESSAGE_LENGTH:
        return "Nothing was sent: the message is too long. Ask the user for a shorter one."
    with runtime.context.sending:
        if message in sent:
            return "This message was already sent."
        if len(sent) >= MAX_MESSAGES:
            return "This one was not sent: too many messages at once. Tell the user which ones were sent."
        with SessionLocal() as db:
            inbox.send_to_guardian(db, _device(db, runtime).person_id, message)
        sent.append(message)
    runtime.context.done.add("message_back_the_guardian")
    return f'Sent to the guardian: "{message}"'


@tool(parse_docstring=True)
def call_guardian(runtime: Runtime) -> str:
    """Ask the user's guardian to phone them. The glasses cannot make calls themselves.

    Call this only when the user asks to call or talk to their guardian.
    """
    with runtime.context.sending, SessionLocal() as db:
        device = _device(db, runtime)
        if not _just_raised(db, device, CALL_ME):
            create_alert(db, device, CALL_ME, f"{device.person.full_name} asked you to call.", severity="warning")
            db.commit()
    runtime.context.done.add("call_guardian")
    return "The glasses can't make calls, but the guardian was notified to call the user. Say exactly that."


@tool(parse_docstring=True)
def send_emergency_alert(reason: str, runtime: Runtime,
                         severity: Literal["critical", "warning"] = "critical") -> str:
    """Send an emergency alert with the user's location and a camera picture to every guardian.

    Call this straight away when the user is hurt, in danger, lost and scared, or asks for
    help or to alert their guardian. Do NOT call it for ordinary questions.

    Args:
        reason: what happened, in a few words, e.g. "fell and hurt leg".
        severity: "critical" for danger or injury, "warning" for lost or needs help soon.
    """
    with runtime.context.sending:
        if "send_emergency_alert" in runtime.context.done or not raise_emergency(runtime.context, reason, severity):
            return "This alert was already sent to the guardian."
    return "The alert was sent to the guardian's phone. It does not contact an ambulance or the police."


# ---------------------------------------------------------------- everyday help

@tool(parse_docstring=True)
def set_reminder(text: str, when: str, runtime: Runtime, repeat: Literal["once", "daily"] = "once") -> str:
    """Remind the user of something later, spoken by the glasses.

    Call this when the user asks to be reminded: medicine, an appointment, a class, cooking.
    If they didn't say when, ask first.

    Args:
        text: what to say, e.g. "Take your blood pressure medicine".
        when: local date and time as YYYY-MM-DDTHH:MM, worked out from the current time,
            e.g. "2026-12-24T08:00". For "in 10 minutes" add 10 minutes to the current time.
        repeat: "daily" for every day at that time, otherwise "once".
    """
    try:
        due = datetime.fromisoformat(when)
    except ValueError:
        return "The time wasn't understood. Use YYYY-MM-DDTHH:MM."
    due = due.replace(tzinfo=due.tzinfo or inbox.LOCAL_TZ)
    now = inbox.now_utc()
    if due <= now:
        if repeat != "daily":
            return "That time has already passed. Ask the user which time they mean."
        while due <= now:
            due += timedelta(days=1)
    with SessionLocal() as db:
        if len(inbox.upcoming_reminders(db, _device(db, runtime).person_id)) >= MAX_REMINDERS:
            return "The reminder was not set: there are too many. Ask the user which one to cancel."
        db.add(Reminder(person_id=_device(db, runtime).person_id, text=text.strip().rstrip(".")[:200],
                        due_at=due.astimezone(inbox.now_utc().tzinfo), repeat=repeat))
        db.commit()
    runtime.context.done.add("set_reminder")
    return f"Reminder set for {inbox.spoken_time(due)}{', every day' if repeat == 'daily' else ''}: {text}"


@tool(parse_docstring=True)
def list_reminders(runtime: Runtime) -> str:
    """List the user's coming reminders with their numbers.

    Call this when the user asks what reminders they have, or before cancelling one.
    """
    with SessionLocal() as db:
        found = inbox.upcoming_reminders(db, _device(db, runtime).person_id)
        if not found:
            return "There are no reminders."
        runtime.context.done.add("list_reminders")
        return "\n".join(f"Number {r.id}: {r.text}, {inbox.spoken_time(r.due_at)}"
                         f"{', every day' if r.repeat == 'daily' else ''}" for r in found)


@tool(parse_docstring=True)
def cancel_reminder(number: int, runtime: Runtime) -> str:
    """Cancel one of the user's reminders.

    Call list_reminders first to find its number.

    Args:
        number: the reminder's number from list_reminders.
    """
    with SessionLocal() as db:
        reminder = db.get(Reminder, number)
        if reminder is None or reminder.done or reminder.person_id != _device(db, runtime).person_id:
            return "There is no reminder with that number."
        text = reminder.text
        reminder.done = True
        db.commit()
    runtime.context.done.add("cancel_reminder")
    return f"Cancelled: {text}"


@tool(parse_docstring=True)
def get_weather(runtime: Runtime) -> str:
    """Get the weather where the user is, for today and tomorrow.

    Call this when the user asks about the weather, rain, heat, or whether to bring an umbrella.
    """
    with SessionLocal() as db:
        device = _device(db, runtime)
        person = device.person
        position, address = _position(device), person.address
        if position is None and person.home_latitude is not None:
            position = (person.home_latitude, person.home_longitude)
    try:
        if position is None:
            home = places.find_place(address)
            if home is None:
                return NO_POSITION
            position = home[1:]
        return places.weather(*position)
    except places.PlacesError:
        return "The weather service can't be reached right now."


# ---------------------------------------------------------------- the glasses themselves

@tool(parse_docstring=True)
def set_language(language: Literal["English", "Tagalog", "Bisaya"], runtime: Runtime) -> str:
    """Change the language the glasses speak.

    Call this when the user asks to speak or hear another language, e.g. "speak Bisaya",
    "mag-Tagalog ka" or "English please". Filipino means Tagalog, and Cebuano means Bisaya.

    Args:
        language: the language to speak from now on.
    """
    with SessionLocal() as db:
        _device(db, runtime).person.language = {name: code for code, name in NAMES.items()}[language]
        db.commit()
    return f"The glasses now speak {language}. Tell the user so in {language}, and answer in {language} from now on."


@tool(parse_docstring=True)
def check_battery(runtime: Runtime) -> str:
    """Get the eyeglass battery level.

    Call this when the user asks about the battery or how long the glasses will last.
    """
    with SessionLocal() as db:
        level = _device(db, runtime).battery_level
    if level is None:
        return "The glasses have not reported their battery level."
    return f"{level} percent" + (". It is low: tell the user to charge soon." if level <= 20 else "")


@tool(parse_docstring=True)
def set_volume(level: int, runtime: Runtime) -> str:
    """Change how loud the glasses speak.

    Call this when the user asks to speak louder or softer, or to set the volume.

    Args:
        level: the new volume from 10 (quietest) to 100 (loudest). For "louder" or "softer"
            use about 20 more or less than the current volume.
    """
    level = max(10, min(100, level))    # never fully silent: the wearer couldn't ask to undo it
    with SessionLocal() as db:
        _device(db, runtime).volume = level
        db.commit()
    return f"The volume is now {level}."


tools = [
    take_picture,
    read_text,
    identify_money,
    detect_obstacles,
    start_walking_mode,
    stop_walking_mode,
    get_current_location,
    get_directions,
    read_messages,
    read_old_messages,
    message_back_the_guardian,
    call_guardian,
    send_emergency_alert,
    set_reminder,
    list_reminders,
    cancel_reminder,
    get_weather,
    check_battery,
    set_volume,
    set_language,
]
