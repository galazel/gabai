"""
Tools the eyeglass assistant can call.

The AI reads each tool's description (the docstring) to decide when to use it, so the
descriptions say exactly when to call the tool and what each argument means.

The bodies are placeholders until the hardware part is connected: each returns a short
message so the assistant can still answer honestly. Replace the `return` in each tool with
the real call to the glasses.
"""
from typing import Literal

from langchain.tools import tool

NOT_CONNECTED = "This feature of the glasses is not connected yet."


# ---------------------------------------------------------------- seeing

@tool(parse_docstring=True)
def take_picture(question: str) -> str:
    """Take a picture with the eyeglass camera and describe what is in front of the user.

    Call this whenever the user asks about anything they would need to see: what is in
    front of them, what an object is, the colour of something, who or what is nearby,
    whether a path is clear. Never describe the surroundings without calling this first.

    Args:
        question: what the user wants to know about the picture, in their words,
            e.g. "what is in front of me" or "what colour is this shirt".
    """
    # TODO(hardware): capture a frame from the camera and describe it.
    return NOT_CONNECTED


@tool(parse_docstring=True)
def read_text() -> str:
    """Read the printed or written text in front of the user using the eyeglass camera.

    Call this when the user asks to read something: a sign, label, menu, book page,
    medicine box, bus or jeepney route sign, receipt, or screen.
    """
    # TODO(hardware): capture a frame and run text recognition (OCR).
    return NOT_CONNECTED


@tool(parse_docstring=True)
def identify_money() -> str:
    """Identify the banknote or coin the user is holding in front of the eyeglass camera.

    Call this when the user asks how much money they are holding or which bill/coin it is.
    """
    # TODO(hardware): capture a frame and recognise the peso denomination.
    return NOT_CONNECTED


@tool(parse_docstring=True)
def detect_obstacles() -> str:
    """Check for obstacles ahead using the eyeglass sensors and say how far away they are.

    Call this when the user asks if the way is clear, if something is in front of them,
    or before they start walking somewhere they are unsure of.
    """
    # TODO(hardware): read the distance sensor / camera and report obstacles and distance.
    return NOT_CONNECTED


# ---------------------------------------------------------------- location and trips

@tool(parse_docstring=True)
def get_current_location() -> str:
    """Get where the user is right now from the eyeglass GPS (street or place name).

    Call this when the user asks where they are, or before giving directions.
    """
    # TODO(hardware): read the GPS fix and turn it into a place name.
    return NOT_CONNECTED


@tool(parse_docstring=True)
def get_directions(destination: str) -> str:
    """Get walking directions from the user's current location to a destination.

    Call this when the user asks how to get somewhere, which way to go, or how far a
    place is. If the user says "school" or "home", pass that word as the destination.

    Args:
        destination: the place to go to, e.g. "UCLM", "home", "Ibo Elementary School".
    """
    # TODO(hardware): start navigation on the glasses and return the next step.
    return NOT_CONNECTED


# ---------------------------------------------------------------- guardian and safety

@tool
def message_back_the_guardian(message: str) -> str:
    """Send a text message from the user to their guardian (parent or carer) in the Gabai app.

    Call this when the user asks to tell, message or ask their guardian something,
    e.g. "tell mom I'm at school". Write the message in the user's own words.
    post on database converstaion directly
    Args:
        message: the text to send to the guardian.
    """

    return NOT_CONNECTED


@tool(parse_docstring=True)
def call_guardian() -> str:
    """Start a voice call from the glasses to the user's guardian.

    Call this only when the user asks to call or talk to their guardian.
    """
    # TODO(hardware): start the call.
    return NOT_CONNECTED


@tool(parse_docstring=True)
def send_emergency_alert(reason: str, severity: Literal["critical", "warning"] = "critical") -> str:
    """Send an emergency alert with the user's location and a camera picture to every guardian.

    Call this straight away when the user is hurt, in danger, lost and scared, or asks for
    help or to alert their guardian. Do NOT call it for ordinary questions.

    Args:
        reason: what happened, in a few words, e.g. "fell and hurt leg".
        severity: "critical" for danger or injury, "warning" for lost or needs help soon.
    """
    # TODO(hardware): raise the alert through the glasses' alert endpoint.
    return NOT_CONNECTED


# ---------------------------------------------------------------- the glasses themselves

@tool(parse_docstring=True)
def check_battery() -> str:
    """Get the eyeglass battery level.

    Call this when the user asks about the battery or how long the glasses will last.
    """
    # TODO(hardware): read the battery level.
    return NOT_CONNECTED


@tool(parse_docstring=True)
def set_volume(level: int) -> str:
    """Change how loud the glasses speak.

    Call this when the user asks to speak louder or softer, or to set the volume.

    Args:
        level: the new volume from 0 (silent) to 100 (loudest). For "louder" or "softer"
            pick a value about 20 higher or lower than normal (normal is 60).
    """
    # TODO(hardware): set the speaker volume.
    return NOT_CONNECTED


tools = [
    take_picture,
    read_text,
    identify_money,
    detect_obstacles,
    get_current_location,
    get_directions,
    message_back_the_guardian,
    call_guardian,
    send_emergency_alert,
    check_battery,
    set_volume,
]
