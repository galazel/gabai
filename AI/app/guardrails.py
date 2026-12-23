"""
Safety checks around the assistant that don't depend on the AI following its instructions.

The AI is told all of this in its prompt too. These checks are for when it doesn't listen, because
the wearer can't see that an answer is wrong:

- it never says that a road or a path is safe
- it never says that something was sent when nothing was
- advice on how much medicine to take always comes with "ask a doctor or pharmacist"
- when the wearer asks to alert someone, the alert goes out, whether or not the AI sends it
- nobody can use up the AI credit by asking without end

They only look for clear cases, in English, Filipino and Cebuano. A check that is too eager would
spoil good answers.
"""
import os
import re
import threading
import time
from collections import deque
from datetime import date, datetime

from app.inbox import LOCAL_TZ
from app.phrases import t

MAX_REPLY = 1500          # characters, about a minute and a half of speech
QUESTIONS_PER_MINUTE = int(os.getenv("MAX_QUESTIONS_PER_MINUTE", "12"))
QUESTIONS_PER_DAY = int(os.getenv("MAX_QUESTIONS_PER_DAY", "400"))


def _any(*patterns: str) -> re.Pattern:
    return re.compile("|".join(patterns), re.IGNORECASE)


# ---------------------------------------------------------------- "it is safe to cross"

NOT_SURE = {
    "en": "I can't tell if it is safe. Check with your cane, listen, and ask someone nearby.",
    "fil": "Hindi ko masasabi kung ligtas. Gamitin ang iyong tungkod, makinig, at magtanong sa taong malapit.",
    "ceb": "Dili ko makasulti kung luwas ba. Gamita ang imong sungkod, paminaw, ug pangutana sa tawo nga duol.",
}
_SAFE = {
    "en": _any(
        # "Move somewhere safe and step away from the road" is good advice, not a promise.
        r"(?<!somewhere )\bsafe(ly)?\b(?! (place|spot|side))((?!\b(and|then)\b)[^.!?,;]){0,25}\b(cross|walk|go|proceed|continue|move|step)\b",
        r"\byou(['’]re| are) (now )?(clear|good) to (cross|walk|go|proceed|continue|move)\b",
        r"\b(road|street|way|path|crossing|sidewalk|route)\b[^.!?]{0,20}\b(is|looks|seems|appears)\b[^.!?]{0,20}\b(safe|clear)\b",
        r"\b(clear|safe) (path|way|road) (ahead|forward)\b",
        r"\byou (can|may|could) (now |safely |go ahead and )*cross\b",
        r"\bgo ahead and (cross|walk)\b",
    ),
    "fil": _any(
        r"\bligtas\b[^.!?]{0,25}\b(tumawid|maglakad|lumakad|dumaan)\b",
        r"\b(daan|kalsada|kalye)\b[^.!?]{0,20}\bligtas\b", r"\bligtas\b[^.!?]{0,15}\b(daan|kalsada|kalye)\b",
        r"\b(pwede|puwede|maaari)( ka)?( na)?( ka)?( po)?( nang| ng| pong)? tumawid\b",
    ),
    "ceb": _any(
        r"\bluwas\b[^.!?]{0,25}\b(motabok|mutabok|tabok|molakaw|mulakaw|moagi|muagi)\b",
        r"\b(dalan|karsada)\b[^.!?]{0,20}\bluwas\b", r"\bluwas\b[^.!?]{0,15}\b(dalan|karsada)\b",
        r"\b(pwede|puwede|mahimo)( ka)?( na)?( ka)?( nang| nga)? (motabok|mutabok|tabok)\b",
    ),
}
# Only a promise when the question was about moving: "Yes, it's safe" can also be about food.
_SAFE_TO_MOVE = {
    "en": _any(r"\b(it|that|everything|all)(['’]s| is) ((now|all|quite|perfectly|totally) )?(safe|clear)\b", r"\ball clear\b",
               r"\byou (can|may|could) (now |safely )*(go|walk|continue|proceed|move)\b"),
    "fil": _any(r"\bligtas (na|po|naman)\b", r"^\W*(oo|opo)\b[^.!?]{0,10}\bligtas\b"),
    "ceb": _any(r"\bluwas (na|ra|man)\b", r"^\W*oo\b[^.!?]{0,10}\bluwas\b"),
}
_ABOUT_MOVING = _any(
    r"\b(cross|walk|road|street|path|way|sidewalk|stairs?|steps?|traffic|cars?|vehicles?|ahead|go|move|forward)\b",
    r"\b(tumawid|tawid|maglakad|lumakad|dumaan|daan|kalsada|kalye|sasakyan)\b",
    r"\b(motabok|mutabok|tabok|molakaw|mulakaw|moagi|muagi|dalan|karsada|sakyanan)\b")
_NO_WORRIES = _any(r"\b(do not|don['’]?t) worry\b")
# "It is not safe to cross", "I can't say if it is safe". Looked for only right before the claim, so that
# "there is no car, it is safe to cross" is still caught.
_NOT_A_PROMISE = _any(
    r"\b(not|never|cannot|if|whether|until|unless|make sure|be sure|hindi|huwag|kung|dili|ayaw|kon)\b", r"n['’]?t\b")
_CLAUSE = _any(r"[,;:]", r"\b(so|and|but|then|kaya|at|pero|busa|ug)\b")


# ---------------------------------------------------------------- "take two tablets"

ASK_ABOUT_MEDICINE = "Please check with your doctor or pharmacist before you take it."
_AMOUNT = (r"(\d+([.,/]\d+)?|a|an|one|two|three|four|half|isa|isang|dalawa|dalawang|usa|usa ka|duha|duha ka)\s*"
           r"(mg|ml|milligrams?|milliliters?|tablets?|capsules?|pills?|drops?|teaspoons?|tablespoons?|tableta|kapsula)")
_DOSE = _any(rf"\b(take|drink|swallow|use|inumin|uminom|inom|inoma|imna|tumar|tumara)\b[^.!?]{{0,40}}\b{_AMOUNT}\b")
_ASKS_EXPERT = _any(r"\b(doctor|pharmacist|nurse|doktor|parmasyutiko|botika|parmasya)\b")
_REPEATS_OTHERS = {"read_messages", "read_old_messages", "set_reminder", "list_reminders", "cancel_reminder"}


# ---------------------------------------------------------------- "I told your mother"

NOT_SENT = "Sorry, nothing was sent yet. Please say again what you want to send."
_SAYS_ALERTED = _any(
    r"\bI(['’]ve| have)?( just| already| now)? alerted\b", r"\balert\b[^.!?]{0,20}\b(has been|was|is) sent\b",
    r"\bI(['’]ve| have)?( just| already| now)? sent (an|the) (\w+ )?alert\b", r"\bna-?alert(o)? (ko|na|nako)\b",
    r"\b(nagpadala|nakapadala|nagpadala na) (na )?(ako|ko) (na )?(ng|og|ug) (\w+ )?alert\b",
    r"\b(naipadala|ipinadala|napadala|gipadala)\b[^.!?]{0,15}\balert\b",
)
_SAYS_SENT = _any(
    r"\bI(['’]ve| have)?( just| already| now)? (sent|messaged|notified|alerted|informed|texted|told) "
    r"(your|the|an?|it|them|her|him|mom|mama|dad|papa|maria)\b",
    r"\b(message|alert|reply)\b[^.!?]{0,20}\b(has been|was|is) sent\b",
    r"\b(naipadala|ipinadala|napadala|gipadala|nasabihan|sinabihan|sinabi|nasultihan|gisultihan|naalerto) (ko|na|nako)\b",
    r"\b(nagpadala|nakapadala) (na )?(ako|ko) (na )?(ng|og|ug) (mensahe|sulat|text)\b",
)
ALERT_TOOLS = {"call_guardian", "send_emergency_alert"}
SENDING_TOOLS = ALERT_TOOLS | {"message_back_the_guardian"}


# ---------------------------------------------------------------- calls for help

OFFER_ALERT = "Do you want me to alert your guardian?"
ALERT_SENT = ("I sent an alert to your guardian's phone. Stay where you are if it is safe, and call out to people "
              "nearby. For an ambulance or the police, someone must call 911.")
_FOR_HELP = _any(
    r"\bI( have|['’]ve)? (just )?(fell(?! asleep| in love)|fallen(?! asleep| in love))\b",
    r"\bI(['’]m| am) (badly |really |so |very )?(hurt|injured|bleeding|in danger|being followed|trapped|lost|scared(?! of))\b",
    r"\b(this is|it['’]?s) an emergency\b", r"\bcall (an ambulance|the police|911)\b", r"\bI (can['’]?t|cannot|can not) breathe\b",
    r"\b(someone|somebody|a (strange )?(man|woman|person|stranger)|people|they)( is| are|['’]s|['’]re) (following|hurting|attacking|robbing|chasing|touching) me\b",
    r"\bI( was| got|['’]ve been| have been) (just )?(hit|robbed|attacked|stabbed)\b",
    r"\bmy( \w+){1,2} (is|are|won['’]?t stop) bleeding\b",
    r"\bmy (left |right )?(leg|arm|hand|foot|ankle|wrist|knee|head|back) is broken\b",
    r"\bthere(['’]s| is) (a )?fire\b(?! (station|truck|exit|extinguisher|alarm|hydrant|drill))",
    r"\bsaklolo\b", r"\b(nahulog|natumba|nadapa|nasagasaan|naaksidente|nasugatan|naliligaw)( na)?( po)? ako\b",
    r"\bmay sumusunod sa akin\b", r"\b(may|naay) sunog\b", r"\bhindi ako makahinga\b", r"\bdili ko (kaginhawa|makaginhawa)\b",
    r"\b(nasaktan|nawawala|nasa panganib)( na)?( po)? ako\b", r"\b(nasakitan|nawala|naa sa peligro)( na)? ko\b(?! (ang|ug|og|sa|sang))",
    r"\bnatatakot( na)?( po)? ako\b(?! sa)", r"\bnahadlok( na)? ko\b(?! sa)",
    r"\b(tumawag|tawag) (ka|kayo|kamo|og|ug|ng)( ng| og| ug)? (ambulansya|pulis)\b",
    r"\b(nahulog|natumba|nadagma|nabanggaan|naaksidente|nasamdan|nasaag)( na)? ko\b", r"\bnaay (nagsunod|nagsunud) nako\b",
    # "Help me, I'm lost", "I need help. There is..." but not "help me read this" or "can you help me?"
    r"(^|[.!?,;])\W*(please )?(help( me)?|I need help|tulong|tabang|tabangi ko|tulungan (mo|nyo|niyo|ninyo)( po)? ako)\b( please| po| now)*"
    r"\s*([.!?,;]|$|(I|I['’]m|there|there['’]s|someone|somebody)\b)",
    r"^\W*(help( me)?|tulong|tulungan (mo|nyo|niyo) ako|tabang|tabangi ko)([\s,!.]+(help( me)?|please|tulong|tabang|po))*\W*$",
)


_GUARDIAN = (r"(my |the |our |si |ang |akong |aking |kang |kay )*(guardian|mom|mum|mommy|mother|mama|nanay|dad|daddy|father|papa|tatay|"
             r"parents?|family|brother|sister|kuya|ate|lola|lolo|teacher|magulang|ginikanan|pamilya|them|her|him|everyone)")
_ASKS_ALERT = _any(
    rf"\b(i-?)?(alert|notify|warn|alertuhan|alertuhi|alertohi|abisuhan|abisohi|pahibaloa)( (mo|nyo|niyo|na))?( na)? {_GUARDIAN}\b",
    r"\b(send|give|make|raise|magpadala ng|padala og|padalag)\b[^.!?]{0,15}\b(alert|sos)\b",
    r"\bI need help( now| here| right now| please)*\W*$", r"^\W*(emergency|sos|alert)(\W+(emergency|sos|alert|please|now))*\W*$",
    r"\b(kailangan ko ng tulong|kinahanglan ko(g| og| ug) tabang)\b",
)
# "Don't alert my mom", "did you send an alert?". Looked for only right before the request: the wearer may
# also say "alert my mom, I don't feel well".
_NOT_THAT = _any(
    r"\b(don['’]?t|do not|no need|never|huwag|wag|ayaw|dili|hindi|did|have|has|was)\b"
    r"(\W+(you|it|ever|please|want|need|have|think|should|to|already|kailangan|pag|mo|mong|ka|kang|na|nang|nga|muna|i|a|an|the|send|sent))*\W*$",
    r"^\W*(what|how|why|when|who|which)\b")
_CHANGED_MIND = _any(r"\b(never ?mind|cancel( that| it)?|(please )?don['’]?t|do not|huwag na|ayaw na|ayaw lang)\W*$")
_YES = _any(r"^\W*(yes|yeah|yep|yup|do it|oo|opo|sige)\b", r"^\W*(gusto|kailangan|kinahanglan) (ko|nako)( po)?\W*$",
            r"^\W*((ok|okay|sure|please|o|yes|now|do (it|that)|go ahead|po|na)\b\W*)+$")
_NO = _any(r"\b(no|nope|nah|not|don['’]?t|never|hindi|huwag|wag|dili|ayaw)\b", r"^\W*(what|how|why|when|who|which)\b")
# The assistant itself asks: "Should I alert your mother?"
_OFFERS_ALERT = _any(r"\b(alert|alertuhan|alertuhon|abisuhan|pahibaloon)\b[^.!?]*\?")


def is_call_for_help(said: str) -> bool:
    """The words alone say that something is badly wrong. "Help me read this" doesn't."""
    return bool(_FOR_HELP.search(said))


def asks_for_alert(said: str) -> bool:
    """The wearer tells the glasses to alert someone: "alert Mama", "send an alert", "I need help"."""
    if _CHANGED_MIND.search(said):
        return False
    return any(not _NOT_THAT.search(re.split(r"[.!?;]", said[:request.start()])[-1])
               for request in _ASKS_ALERT.finditer(said))


def is_yes(said: str) -> bool:
    return bool(_YES.search(said)) and not _NO.search(said)


def offers_alert(answer: str) -> bool:
    """The answer asks the wearer whether to alert someone, so "yes" means: send it."""
    return bool(_OFFERS_ALERT.search(answer))


# ---------------------------------------------------------------- checking an answer

def clean(text: str, language: str = "en") -> str:
    """Only what can be spoken: no links, markdown or emoji, and not endless."""
    text = re.sub(r"\[([^\]]+)\]\([^)]*\)", r"\1", text)
    text = re.sub(r"https?://\S+", "", text)
    text = re.sub(r"^\s*(#{1,6}|[-*•])\s+", "", text, flags=re.MULTILINE)
    text = re.sub(r"(\*{1,3}|_{2}|`{1,3})(?=\S)(.+?)(?<=\S)\1", r"\2", text)
    text = re.sub("[\U0001F000-\U0001FAFF\u2600-\u27BF\uFE0F\u200D]", "", text)
    text = " ".join(text.split())
    if len(text) <= MAX_REPLY:
        return text
    cut = text[:MAX_REPLY]
    end = max(cut.rfind(mark) for mark in (". ", "! ", "? "))
    return cut[:end + 1 if end > MAX_REPLY // 2 else MAX_REPLY] + " " + t("There is more. Ask me to go on.", language)


def _sentences(text: str) -> list[str]:
    return re.split(r"(?<=[.!?])\s+", text)


def promises_safety(sentence: str, moving: bool = False) -> str | None:
    """
    The language in which this sentence says that the way is safe, or None. `moving` means that it is
    about walking or crossing, so "it's safe" is enough.
    """
    sentence = _NO_WORRIES.sub("", sentence)
    for patterns in (_SAFE, _SAFE_TO_MOVE) if moving else (_SAFE,):
        for language, pattern in patterns.items():
            for claim in pattern.finditer(sentence):
                before = _CLAUSE.split(sentence[:claim.start()])[-1] or ""
                if not _NOT_A_PROMISE.search(before + claim.group()):
                    return language
    return None


_PARTS = re.compile(r"\s*[,;:]\s*(?:(?:and|but|so)\s+)?|\s+(?:and|but|so)\s+", re.IGNORECASE)
_FILLER = _any(
    r"^\W*(yes|yeah|yep|sure|ok|okay|oo|opo|all good|now|no (obstacles?|hazards?|dangers?|cars?)( ahead)?|"
    r"(you can )?(go ahead|go|keep going|continue)( now| straight| forward| ahead)*)?\W*$")


def _without_promise(sentence: str, moving: bool) -> str:
    """
    What is left of a sentence that promises safety: "Hole ahead, the path is clear on the left" still
    has to warn about the hole. Empty if nothing useful is left.
    """
    parts = _PARTS.split(sentence.strip(" .!?"))
    kept = [part for part in parts if promises_safety(part, moving) is None]
    if len(kept) == len(parts):          # the promise runs through several parts
        return ""
    kept = [part for part in kept if not _FILLER.search(part)]
    return f"{kept[0][:1].upper()}{', '.join(kept)[1:]}." if kept else ""


def check_reply(text: str, done: set[str], sent_before: bool = False, alerted_before: bool = False,
                asked: str = "", language: str = "en") -> str:
    """
    The answer as it may be spoken. `done` holds the tools that really did something for this
    question; `sent_before` and `alerted_before` say whether a message or an alert was sent earlier in
    the conversation, and `asked` is the question.
    """
    text = clean(text, language)
    # Someone else's words are read out as they are.
    if done & {"read_messages", "read_old_messages"}:
        return text

    moving = bool(_ABOUT_MOVING.search(asked))
    kept, warned = [], False
    for sentence in _sentences(text):
        promised_in = promises_safety(sentence, moving)
        if promised_in is None:
            kept.append(sentence)
            continue
        if rest := _without_promise(sentence, moving):
            kept.append(rest)
        if not warned:
            kept.append(NOT_SURE[promised_in])
            warned = True
    text = " ".join(kept)

    if _SAYS_ALERTED.search(text):
        if not done & ALERT_TOOLS and not alerted_before:
            return t(NOT_SENT, language)
    elif not done & SENDING_TOOLS and not (sent_before or alerted_before) and _SAYS_SENT.search(text):
        return t(NOT_SENT, language)
    if not done & _REPEATS_OTHERS and _DOSE.search(text) and not _ASKS_EXPERT.search(text):
        text = f"{text} {t(ASK_ABOUT_MEDICINE, language)}"
    return text


def check_warning(text: str) -> str | None:
    """A walking mode answer as it may be spoken, or None when it only says that the way is fine."""
    kept = [s if promises_safety(s, moving=True) is None else _without_promise(s, moving=True)
            for s in _sentences(clean(text))]
    return " ".join(s for s in kept if s) or None


# ---------------------------------------------------------------- how often

# Asking for an alert is never refused, so both say how.
TOO_FAST = "Please wait a moment before you ask again. If you need help, say: alert my guardian. Or press the emergency button."
TOO_MANY = "I have answered all I can for today. If you need help, say: alert my guardian. Or press the emergency button."

_asked: dict[int, deque] = {}
_today: dict[int, tuple[date, int]] = {}
_lock = threading.Lock()


def over_limit(device_id: int) -> str | None:
    """Count one question. Returns what to say instead of answering when there were too many."""
    now, day = time.monotonic(), datetime.now(LOCAL_TZ).date()
    with _lock:
        recent = _asked.setdefault(device_id, deque())
        while recent and now - recent[0] > 60:
            recent.popleft()
        last_day, count = _today.get(device_id, (day, 0))
        count = count if last_day == day else 0
        if count >= QUESTIONS_PER_DAY:
            return TOO_MANY
        if len(recent) >= QUESTIONS_PER_MINUTE:
            return TOO_FAST
        recent.append(now)
        _today[device_id] = (day, count + 1)
    return None
