"""Emergency alerts for every person the signed-in guardian looks after."""
from fastapi import APIRouter, Depends, Query
from sqlalchemy.orm import Session

from app import schemas
from app.database import get_db
from app.deps import (
    alert_for_user, alert_out, get_current_user, get_or_create_conversation, person_for_user, user_person_ids
)
from app.models import EmergencyAlert, User

router = APIRouter(prefix="/api/alerts", tags=["alerts"])


@router.get("", response_model=list[schemas.AlertOut])
def list_alerts(
    person_id: int | None = Query(None),
    limit: int = Query(100, ge=1, le=500),
    user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
):
    if person_id is not None:
        ids = [person_for_user(db, user, person_id).id]
    else:
        ids = user_person_ids(db, user)
    if not ids:
        return []
    alerts = (
        db.query(EmergencyAlert)
        .filter(EmergencyAlert.person_id.in_(ids))
        .order_by(EmergencyAlert.created_at.desc())
        .limit(limit)
        .all()
    )
    return [alert_out(a) for a in alerts]


@router.get("/{alert_id}", response_model=schemas.AlertOut)
def get_alert(alert_id: int, user: User = Depends(get_current_user), db: Session = Depends(get_db)):
    """Opening an alert marks it as read."""
    alert = alert_for_user(db, user, alert_id)
    if not alert.is_read:
        alert.is_read = True
        db.commit()
        db.refresh(alert)
    return alert_out(alert)


@router.patch("/{alert_id}", response_model=schemas.AlertOut)
def update_alert(alert_id: int, data: schemas.AlertUpdate,
                 user: User = Depends(get_current_user), db: Session = Depends(get_db)):
    alert = alert_for_user(db, user, alert_id)
    alert.status = data.status
    alert.is_read = True
    db.commit()
    db.refresh(alert)
    return alert_out(alert)


@router.get("/{alert_id}/conversation", response_model=schemas.ConversationOut)
def alert_conversation(alert_id: int, user: User = Depends(get_current_user), db: Session = Depends(get_db)):
    alert = alert_for_user(db, user, alert_id)
    conv = get_or_create_conversation(db, "emergency", alert.person_id, alert_id=alert.id)
    return schemas.ConversationOut(id=conv.id, type=conv.type, person_id=alert.person_id,
                                   title=f"{alert.person.full_name} · Emergency")


