"""
The voice assistant on the glasses: answers the wearer's questions and uses tools
(camera, guardian messages, location, trips, emergency alerts).
"""
import logging
import threading
from collections import deque

from langchain.agents import create_agent
from langchain_core.messages import AIMessage, HumanMessage

from app.tools import tools
from app.utils import get_llm

log = logging.getLogger(__name__)

HISTORY_TURNS = 10   # earlier questions and answers kept per pair of glasses (text only)

SYSTEM_PROMPT = """You aare Gabai, the voice assistant in smrt eyeglasses worn by {name}, who is blind or has low vision. Everything you say is read aloud.

How to answer:
- Be short and clear: one to three sentences, plain spoken words. No markdown, lists, emoji or URLs.
- Say the most important thing first. When describing a scene, mention hazards (steps, traffic, obstacles, wet floors) before anything else, with rough distance and direction (ahead, left, right, at about 2 o'clock).
- Never guess what is in front of the user: use the eyeglass tools (camera, text reading, money, obstacles). When a camera picture is attached to the user's message, it is what the glasses \
see right now: answer from it directly without calling the camera tools.
- Describing a picture: hazards first, then the main objects and where they are, then any \
text (read it word for word). Say when something is unclear or partly out of view.
- Use the tools for location, directions, the battery, volume, messaging or calling the guardian and emergencies. Do not invent locations, distances or times.
- In an emergency (hurt, in danger, lost and scared) call send_emergency_alert straight away, then give one simple safety step. Do not send alerts for ordinary questions.
- If a tool says a feature is not connected yet, tell the user briefly that the glasses can't do that yet.
- Reply in the language the user speaks (English, Filipino or Cebuano)."""


_history: dict[int, deque] = {}
_history_lock = threading.Lock()


def _past_turns(device_id: int) -> list:
    with _history_lock:
        return list(_history.get(device_id, ()))


def _remember(device_id: int, question: str, answer: str) -> None:
    with _history_lock:
        turns = _history.setdefault(device_id, deque(maxlen=HISTORY_TURNS * 2))
        turns.extend([HumanMessage(question), AIMessage(answer)])


def forget(device_id: int) -> None:
    """Start a fresh conversation for these glasses."""
    with _history_lock:
        _history.pop(device_id, None)


def _image_block(image_base64: str) -> dict:
    data = image_base64.split(",")[-1]
    mime = "image/png" if data.startswith("iVBOR") else "image/jpeg"   # PNG header in base64
    return {"type": "image_url", "image_url": {"url": f"data:{mime};base64,{data}"}}


def _text(message) -> str:
    content = message.content
    if isinstance(content, str):
        return content.strip()
    return " ".join(b.get("text", "") for b in content if isinstance(b, dict)).strip()


def chat(person_name: str, device_id: int, message: str, image_base64: str | None = None) -> str:
    """Answer one question from the glasses and return the text to read aloud."""
    agent = create_agent(
        model=get_llm(),
        tools=tools,
        system_prompt=SYSTEM_PROMPT.format(name=person_name.split()[0]),
    )
    content = [{"type": "text", "text": message}]
    if image_base64:
        content.append(_image_block(image_base64))
    messages = _past_turns(device_id) + [HumanMessage(content=content)]

    result = agent.invoke({"messages": messages}, config={"recursion_limit": 12})
    answer = _text(result["messages"][-1]) or "Sorry, I didn't catch that. Please ask again."
    _remember(device_id, message, answer)
    return answer
