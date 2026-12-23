"""
Keeps the place name in the app in step with the GPS position of the glasses.

The glasses only send coordinates. The name ("A. C. Cortes Avenue, Mandaue City") is looked up in
the background, so a slow map service never delays a reply or an alert.
"""
import logging
import threading
from concurrent.futures import ThreadPoolExecutor

from sqlalchemy import event
from sqlalchemy.orm import Session

from app import places
from app.database import SessionLocal
from app.deps import distance_m
from app.models import EmergencyAlert, PersonDevice

log = logging.getLogger(__name__)

SAME_PLACE = 60      # metres: a name still fits this far from where it was looked up

Position = tuple[float, float]
_named: dict[int, Position] = {}       # where each device's last_location belongs to
_lock = threading.Lock()
_worker = ThreadPoolExecutor(max_workers=1, thread_name_prefix="places")     # the map service wants one request at a time


def _near(a: Position | None, b: Position | None) -> bool:
    return a is not None and b is not None and distance_m(*a, *b) <= SAME_PLACE


def named(device_id: int, position: Position) -> None:
    """The device's last_location was just set to the name of this position."""
    with _lock:
        _named[device_id] = position


def name_at(device: PersonDevice, position: Position) -> str | None:
    """The known place name, if it belongs to this position."""
    with _lock:
        known = _named.get(device.id)
    return device.last_location if _near(known, position) else None


def follow(db: Session, device: PersonDevice) -> None:
    """The glasses reported a position. Once it is saved, look up its name if they moved."""
    here = (device.latitude, device.longitude)
    if not name_at(device, here):
        _after_commit(db, _name_device, device.id, here)


def name_alert(db: Session, alert: EmergencyAlert) -> None:
    """Once the alert is saved, fill in the name of the place where it happened."""
    db.flush()                           # gives the alert its id
    _after_commit(db, _name_alert, alert.id, (alert.latitude, alert.longitude))


def _after_commit(db: Session, job, *args) -> None:
    event.listen(db, "after_commit", lambda _session: _worker.submit(job, *args), once=True)


def _look_up(position: Position) -> str | None:
    try:
        return places.place_name(*position)
    except places.PlacesError as exc:
        log.warning("No place name: %s", exc)
        return None


def _still_needed(device: PersonDevice | None, position: Position) -> bool:
    """False if the glasses were unpaired, moved on (that position has its own turn) or got a name meanwhile."""
    return (device is not None and (device.latitude, device.longitude) == position
            and name_at(device, position) is None)


def _name_device(device_id: int, position: Position) -> None:
    try:
        with SessionLocal() as db:       # asked first too, so a queue of old positions costs nothing
            if not _still_needed(db.get(PersonDevice, device_id), position):
                return
        name = _look_up(position)
        with SessionLocal() as db:
            device = db.get(PersonDevice, device_id)
            if not _still_needed(device, position):
                return
            # An old name next to a new position would mislead, so without a name it is cleared.
            device.last_location = name
            db.commit()
        if name:
            named(device_id, position)
    except Exception:
        log.exception("Couldn't name the position of device %s", device_id)


def _name_alert(alert_id: int, position: Position) -> None:
    try:
        name = _look_up(position)
        with SessionLocal() as db:
            alert = db.get(EmergencyAlert, alert_id)
            if name and alert is not None and not alert.location_detected:
                alert.location_detected = name
                db.commit()
    except Exception:
        log.exception("Couldn't name the place of alert %s", alert_id)
