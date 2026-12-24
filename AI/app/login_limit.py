"""
Slows down password guessing, and keeps sign-in requests from slowing down emergency alerts.

Only wrong passwords count. The limit is per email and address together, so a stranger who keeps
guessing can't lock the guardian out of their own phone.
"""
import threading
import time

WINDOW_SECONDS = 15 * 60
WRONG_PER_ACCOUNT = 5       # for one email from one address
WRONG_PER_ADDRESS = 30      # from one address, whatever the email
NEW_ACCOUNTS_PER_ADDRESS = 10
MAX_REQUEST_BYTES = 64 * 1024

_lock = threading.Lock()
_tries: dict[tuple, list[float]] = {}


def _keys(email: str, address: str) -> list[tuple[tuple, int]]:
    return [((address, email), WRONG_PER_ACCOUNT), ((address,), WRONG_PER_ADDRESS)]


def start(email: str, address: str) -> float | None:
    """
    Before checking a password. None if it may be tried, otherwise the seconds to wait.

    The try counts as wrong until `succeeded` takes it back, so many guesses sent at the same
    moment can't all slip through.
    """
    return _count(_keys(email, address))


def may_register(address: str) -> bool:
    return _count([((address, None), NEW_ACCOUNTS_PER_ADDRESS)]) is None


def _count(keys: list[tuple[tuple, int]]) -> float | None:
    now = time.monotonic()
    with _lock:
        for key in [k for k, times in _tries.items() if times[-1] <= now - WINDOW_SECONDS]:
            del _tries[key]
        for key, limit in keys:
            recent = [t for t in _tries.get(key, []) if t > now - WINDOW_SECONDS]
            if len(recent) >= limit:
                return recent[-limit] + WINDOW_SECONDS - now
        for key, _ in keys:
            _tries[key] = [t for t in _tries.get(key, []) if t > now - WINDOW_SECONDS] + [now]
    return None


def succeeded(email: str, address: str) -> None:
    """The password was right: forget the wrong tries for this account, and this one for the address."""
    with _lock:
        _tries.pop((address, email), None)
        times = _tries.get((address,))
        if times:
            times.pop()
            if not times:
                del _tries[(address,)]


class SmallSignInRequests:
    """Refuses a huge request to /api/auth before it is read into memory."""

    def __init__(self, app):
        self.app = app

    async def __call__(self, scope, receive, send):
        if scope["type"] != "http" or not scope["path"].startswith("/api/auth/"):
            return await self.app(scope, receive, send)
        body, more = b"", True
        while more:
            message = await receive()
            if message["type"] != "http.request":
                return
            body += message.get("body", b"")
            more = message.get("more_body", False)
            if len(body) > MAX_REQUEST_BYTES:
                await send({"type": "http.response.start", "status": 413,
                            "headers": [(b"content-type", b"application/json"), (b"connection", b"close")]})
                return await send({"type": "http.response.body", "body": b'{"detail":"That is too much text"}'})
        read = False

        async def again():
            nonlocal read
            if read:
                return await receive()
            read = True
            return {"type": "http.request", "body": body, "more_body": False}

        await self.app(scope, again, send)
