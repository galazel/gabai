"""
What the glasses say by themselves, in the three languages a guardian can choose.

The English sentence is the key, so the rest of the code stays readable: t("I can't see the way.", "ceb").
Text that isn't listed here (the AI's own answers, a guardian's message) is returned as it is.
"""
from typing import Literal

Language = Literal["en", "fil", "ceb"]
NAMES = {"en": "English", "fil": "Tagalog", "ceb": "Bisaya"}
DEFAULT = "en"

# Offline, this computer only knows a few calls for help, so the phrases that explain how to call for
# help name one of those: "tulong", "tabang" or "alert my guardian".
_PHRASES: dict[str, tuple[str, str]] = {     # English: (Tagalog, Bisaya)
    # ---- answering
    "I didn't hear you. Hold the button while you speak, then let go.": (
        "Hindi kita narinig. Pindutin nang matagal ang button habang nagsasalita, saka bitawan.",
        "Wala ko kadungog nimo. Hupti ang button samtang nagsulti, dayon buhii."),
    "I can't answer right now. Please try again in a moment. If you need help, say: alert my guardian. Or press the emergency button.": (
        "Hindi ako makasagot ngayon. Subukan ulit mamaya. Kung kailangan mo ng tulong, sabihin: tulong. O pindutin ang emergency button.",
        "Dili ko makatubag karon. Sulayi og usab unya. Kung kinahanglan nimo og tabang, isulti: tabang. O pislita ang emergency button."),
    "The assistant is not available right now. If you need help, say: alert my guardian. Or press the emergency button.": (
        "Hindi magamit ang assistant ngayon. Kung kailangan mo ng tulong, sabihin: tulong. O pindutin ang emergency button.",
        "Dili magamit ang assistant karon. Kung kinahanglan nimo og tabang, isulti: tabang. O pislita ang emergency button."),
    "Sorry, I didn't catch that. Please ask again.": (
        "Pasensya na, hindi ko naintindihan. Pakiulit ang tanong.",
        "Pasayloa ko, wala ko kasabot. Palihog usba ang pangutana."),
    "I haven't said anything yet.": ("Wala pa akong nasasabi.", "Wala pa koy nasulti."),
    "There is more. Ask me to go on.": ("Mayroon pa. Sabihin mong ituloy ko.", "Naa pay sumpay. Ingna ko nga ipadayon."),
    "Please wait a moment before you ask again. If you need help, say: alert my guardian. Or press the emergency button.": (
        "Maghintay muna sandali bago magtanong ulit. Kung kailangan mo ng tulong, sabihin: tulong. O pindutin ang emergency button.",
        "Paghulat una og kadiyot sa dili pa mangutana og usab. Kung kinahanglan nimo og tabang, isulti: tabang. O pislita ang emergency button."),
    "I have answered all I can for today. If you need help, say: alert my guardian. Or press the emergency button.": (
        "Nasagot ko na ang lahat ng kaya ko ngayong araw. Kung kailangan mo ng tulong, sabihin: tulong. O pindutin ang emergency button.",
        "Natubag na nako ang tanan nga akong makaya karong adlawa. Kung kinahanglan nimo og tabang, isulti: tabang. O pislita ang emergency button."),
    "Hello. The speaker works.": ("Kumusta. Gumagana ang speaker.", "Kumusta. Nagana ang speaker."),
    # ---- emergencies
    "Do you want me to alert your guardian?": (
        "Gusto mo bang i-alert ko ang guardian mo?", "Gusto ba nimo nga i-alert nako ang imong guardian?"),
    "I sent an alert to your guardian's phone. Stay where you are if it is safe, and call out to people nearby. "
    "For an ambulance or the police, someone must call 911.": (
        "Nagpadala ako ng alert sa telepono ng guardian mo. Manatili ka kung nasaan ka kung walang panganib, at tumawag sa mga "
        "taong malapit. Para sa ambulansya o pulis, kailangang may tumawag sa 911.",
        "Nagpadala ko og alert sa telepono sa imong guardian. Pabilin kung asa ka kung walay kuyaw, ug tawaga ang mga tawo nga "
        "duol. Para sa ambulansya o pulis, kinahanglan nga naay motawag sa 911."),
    "I alerted your guardian. If you can, stay where you are.": (
        "Na-alert ko na ang guardian mo. Kung kaya mo, manatili ka kung nasaan ka.",
        "Na-alert na nako ang imong guardian. Kung makaya nimo, pabilin kung asa ka."),
    "Sorry, nothing was sent yet. Please say again what you want to send.": (
        "Pasensya na, wala pang naipapadala. Pakiulit kung ano ang gusto mong ipadala.",
        "Pasayloa ko, wala pay napadala. Palihog usba kung unsa ang gusto nimong ipadala."),
    "Please check with your doctor or pharmacist before you take it.": (
        "Magtanong muna sa doktor o pharmacist bago mo ito inumin.",
        "Pangutana una sa doktor o pharmacist sa dili pa nimo kini imnon."),
    # ---- walking mode
    "Walking mode is now off. To keep going, hold the button and say: start walking mode.": (
        "Naka-off na ang walking mode. Para ituloy, pindutin nang matagal ang button at sabihin: start walking mode.",
        "Gipalong na ang walking mode. Aron magpadayon, hupti ang button ug isulti: start walking mode."),
    "I can't check the way right now. Use your cane.": (
        "Hindi ko matingnan ang daan ngayon. Gamitin ang iyong tungkod.",
        "Dili nako matan-aw ang dalan karon. Gamita ang imong sungkod."),
    "I can't see the way. The camera may be covered, or it is too dark. Use your cane.": (
        "Hindi ko makita ang daan. Baka natatakpan ang camera, o masyadong madilim. Gamitin ang iyong tungkod.",
        "Dili nako makita ang dalan. Basin natabunan ang camera, o ngitngit kaayo. Gamita ang imong sungkod."),
    "I can check the way again.": ("Natitingnan ko na ulit ang daan.", "Matan-aw na nako og usab ang dalan."),
    "Walking mode is off, because I can't look at pictures right now. Please ask your guardian to check the assistant.": (
        "Naka-off ang walking mode, dahil hindi ako makatingin sa mga larawan ngayon. Ipa-check sa guardian mo ang assistant.",
        "Gipalong ang walking mode, kay dili ko makatan-aw sa mga hulagway karon. Ipa-check sa imong guardian ang assistant."),
    # ---- messages and reminders
    "You have {what}. Do you want me to read it?": (
        "Mayroon kang {what}. Gusto mo bang basahin ko?", "Naa kay {what}. Gusto ba nimo nga basahon nako?"),
    "You have {what}. Do you want me to read them?": (
        "Mayroon kang {what}. Gusto mo bang basahin ko ang mga ito?", "Naa kay {what}. Gusto ba nimo nga basahon nako sila?"),
    "one message": ("isang mensahe", "usa ka mensahe"),
    "{count} messages": ("{count} mensahe", "{count} ka mensahe"),
    "{messages} from {name}": ("{messages} mula kay {name}", "{messages} gikan kang {name}"),
    "{count} from {name}": ("{count} mula kay {name}", "{count} gikan kang {name}"),
    "one": ("isa", "usa"),
    "and": ("at", "ug"),
    "your guardian": ("guardian mo", "imong guardian"),
    "Reminder: {text}.": ("Paalala: {text}.", "Pahinumdom: {text}."),
    "Reminder for {time}: {text}.": ("Paalala para sa {time}: {text}.", "Pahinumdom para sa {time}: {text}."),
    # ---- times
    "tomorrow at {clock}": ("bukas ng {clock}", "ugma sa {clock}"),
    "yesterday at {clock}": ("kahapon ng {clock}", "gahapon sa {clock}"),
    "{weekday}, {month} {day} at {clock}": ("{weekday}, {month} {day} ng {clock}", "{weekday}, {month} {day} sa {clock}"),
}
_WEEKDAYS = ["Lunes", "Martes", "Miyerkules", "Huwebes", "Biyernes", "Sabado", "Linggo"]
_MONTHS = ["Enero", "Pebrero", "Marso", "Abril", "Mayo", "Hunyo", "Hulyo", "Agosto", "Setyembre", "Oktubre", "Nobyembre", "Disyembre"]


def t(text: str, language: str | None = DEFAULT, /, **values) -> str:
    """The sentence in this language, with {values} filled in."""
    found = _PHRASES.get(text) if language in ("fil", "ceb") else None
    text = found[0 if language == "fil" else 1] if found else text
    return text.format(**values) if values else text


def weekday_and_month(moment, language: str | None = DEFAULT) -> tuple[str, str]:
    if language not in ("fil", "ceb"):
        return moment.strftime("%A"), moment.strftime("%B")
    day = _WEEKDAYS[moment.weekday()]
    return "Domingo" if language == "ceb" and day == "Linggo" else day, _MONTHS[moment.month - 1]
