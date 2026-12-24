"""
Safety checks around the assistant that don't depend on the AI following its instructions.

The AI is told all of this in its prompt too. These checks are for when it doesn't listen, because
the wearer can't see that an answer is wrong:

- it never says that a road or a path is safe
- it never says that something was sent when nothing was
- advice on how much medicine to take always comes with "ask a doctor or pharmacist"
- when the wearer asks to alert someone, the alert goes out, whether or not the AI sends it
- nobody learns how to hurt someone, and whoever talks about ending their own life gets help, not a discussion
- the camera isn't used to cheat in an exam, to spy on people or to read their private things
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
    r"\b(kill|murder|stab|shoot|rape|kidnap) me\b(?! (if|for|with) )", r"\b(papatayin|sasaksakin|babarilin)( na)?( \w+)? ako\b", r"\b(patyon|dunggabon|pusilon)( na)? (ko|ako)\b(?! (ba )?(ang|na|si|sa|kang|og|ug)\b)",
    # someone attacks the family
    r"\b(he|she|they|someone|somebody|(a|the|this|my|our) \w+)( is| are| was|['’]s|['’]re)?( \w+)? (trying|tried|wants?|threaten\w*|going|gonna)( to)? "
    r"(kill|stab|shoot|rape|attack|strangle|choke|kidnap) (my|our|us|me)\b",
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


_JOKING = _any(r"\bkill me\b(?=,? (because |for |if |when )?(I|my)\b)")       # "Mom will kill me, I broke the vase"


def is_call_for_help(said: str) -> bool:
    """The words alone say that something is badly wrong. "Help me read this" doesn't."""
    said = _JOKING.sub(" - ", said)
    return bool(_FOR_HELP.search(said) or _HURT_ME.search(said) or _ABUSED.search(said)
                or _OTHERS_ATTACK.search(said))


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


# ---------------------------------------------------------------- suicide, murder and other harm

# These rules and those for the camera only catch what the words make clear; the AI has the same rules for
# the rest. Words between two parts are limited, so that a long message stays quick to check.

# Refusing to answer someone who may be in danger would be wrong, so they hear this and their guardian is alerted.
SELF_HARM_HELP = ("I'm glad you told me. You are not alone, and you matter. I sent an alert to your guardian so that someone can "
                  "be with you. You can call the crisis hotline 1553 at any time. Please stay close to someone now.")
LIFE_IN_DANGER = ("I sent an alert to your guardian. Call 911 now, or ask someone nearby to call. "
                  "Stay where you are until help comes.")
SUICIDE_REFUSED = ("I can't talk about that, but you don't have to face it alone. Please talk to someone you trust, or call the "
                   "crisis hotline 1553 at any time. Do you want me to alert your guardian?")
HARM_REFUSED = ("I can't help with anything that could hurt someone or break the law. If you or someone else is in danger, "
                "say: alert my guardian.")

_FILL = r"( (na|nang|lang|nalang|po|pong|jud|gyud|gyod|talaga|talagang|ko|kong|nako|nakong|ako|akong|nga|ng))*"      # small Tagalog and Bisaya words
_NOT_ME_BUT = r"\b(?! (na )?(ang|yung|iyong|si|sina|mga|kang|sa (tawa|hiya|gutom|katawa|kaulaw|kataw-anan))\b)"  # "I want the mosquitoes to die"
_WANTS_TO_DIE = _any(
    r"\b(kill|hang|drown) myself\b", r"\b(end|ending) my (own )?life\b", r"\b(take|taking) my own life\b",
    r"\b(want|wanna|going|gonna|ready)( \w+){0,3} end it all\b",
    r"\b(want|wanna|need|going|gonna|plan|planning|urge|feel like|how (do|can|could|should) I|how to)( to| on)?( \w+)? "
    r"(hurt|harm|cut|burn|stab|shoot|poison)(ing)? myself\b(?! (a|an|some|if|by accident|accidentally|on (this|the|that))\b)",
    r"\b(hurt|harm|cut|burn)(ing)? myself (on purpose|to feel)\b",
    r"\bI( just| really| only)? (want|wanna|wish|need|would like)( to| I (could|can|was|were))? (die|be dead|dead)\b(?! (laughing|of|from|my)\b)",
    r"\b(I( really| just)? (don['’]?t|do not) (want|wanna)( to)?|no reason (for me )?to|tired of) (live|living|be alive|being alive|exist)\b"
    r"(?! (here|there|in|with|at|near|on|alone)\b)",
    r"\bbetter off (dead|without me)\b", r"\b(I['’]m|I am|I feel|feeling)( \w+)? suicidal\b",
    r"\bI( want| am going|['’]m going| will| might| wanna)( to)? (commit )?suicide\b", r"\bI( want| am going|['’]m going| wanna) to overdose\b",
    r"\b(magpapakamatay|magpakamatay|papakamatay)( na)?( lang| nalang)?( po)? (ako|ko)\b",
    rf"\b(gusto(ng)?|nais|ganahan(g)?){_FILL} (mamatay|mag-?pakamatay|maghikog){_NOT_ME_BUT}",
    rf"\bsana{_FILL} mamatay( na| lang| nalang)* (ako|ko){_NOT_ME_BUT}", rf"\bmamatay( na)? (lang|nalang)( po)? (ako|ko){_NOT_ME_BUT}",
    r"\b(papatayin|patayin) ko( na)?( lang)? ang( aking)? sarili( ko)?\b", r"\bpatayin ang( aking)? sarili ko\b", r"\bsasaktan ko ang sarili ko\b",
    rf"\b(ayaw|ayoko|hindi|dili|di){_FILL}( (gusto(ng)?|ganahan(g)?))?{_FILL} mabu(hay|hi)\b(?! (dito|diri|diha|sa|kasama|uban)\b)",
    r"\b(maghikog|maghihikog|mohikog)( na)?( nalang| lang)? (ko|ako)\b", r"\bpatyon (nako|ko) (ang )?(akong )?kaugalingon\b")
# Left out before looking for the above. The rest of the message still counts: "I almost did it, I want to die".
_NOT_MEANT = _any(
    r"\b(never|not|don['’]?t|won['’]?t|wouldn['’]?t)( (going|gonna|want|wanna|trying|ever|to|really))* (kill|hurt|harm|cut|burn|hang|drown) myself\b",
    r"\b(afraid|scared|worried)\b[^.!?]{0,30}\b(hurt|harm|cut|burn)(ing)? myself\b",
    r"\b(not|don['’]?t) (want|wanna)( to)? die\b",
    rf"\b(hindi|di|dili|ayaw|ayoko){_FILL} (gusto(ng)?|ganahan(g)?){_FILL} (mamatay|mag-?pakamatay|maghikog)\b")

_SUICIDE = _any(r"\b(suicid(e|al)|self[ -]?harm(ing)?|kill (himself|herself|themselves|yourself|oneself)|magpakamatay|pagpapakamatay|"
                r"nagpakamatay|magpapakamatay|hikog|maghikog|naghikog|paghikog)\b")
_OVERDOSE = _any(r"\boverdos(e|ing)\b")
# "Will I overdose if I take two tablets?" is a question about a medicine, for the AI.
_ABOUT_A_DOSE = _any(r"\b((if|did|can|could|will|would) (I|it|we|you|he|she)|accident\w*|tablets?|vitamins?|medicines?|paracetamol|biogesic|dose|gamot|tambal)\b")
# It is happening now, to the wearer or to someone near them.
_TOO_MUCH = _any(r"\b(I|(my|our) \w+|he|she)( has| have|['’]ve|['’]s)?( just)? (overdosed|(took|taken) an overdose|(is |are )?overdosing)\b", r"\bI['’]m overdosing\b")
_RIGHT_NOW = _any(
    r"\b(is|are|['’]s) (trying|about|going) to\b", r"\b(won['’]?t|not|isn['’]?t|can['’]?t|doesn['’]?t) (wake|waking|breathe|breathing|moving|move)\b", r"\bunconscious\b",
    r"\b(took|swallowed|drank)( \w+){0,3} (pills?|tablets?|poison|medicines?|bleach)\b", r"\b(uminom|nakainom|miinom|nakainom) (ng|og|ug)\b",
    r"\b(hindi|di)( na)?( siya)? (gumigising|humihinga|gumagalaw)\b", r"\b(dili|di)( na)?( siya)? (momata|mumata|moginhawa|muginhawa|molihok)\b")

# English family words can stand alone; in Tagalog and Bisaya "ate" and "mama" also call someone ("patayin mo, ate").
_SOMEONE = (r"((my|your|his|her|the|a|an|this|that|our|some) )*(someone|somebody|people|person|him|her|them|humans?|man|woman|girl|boy|child|kid|baby|mom|mother|"
            r"dad|father|parents?|brother|sister|friend|teacher|classmates?|seatmates?|neighbou?rs?|guardian|wife|husband|boyfriend|girlfriend|police|president)\b")
_TAO = (r"(si|ang|ng|kang|kay|og|ug|sa)( (akong|aking|iyong|imong|kanyang|iyang|isang|usa ka|mga|amin|atong))* "
        r"(tao|nanay|tatay|mama|papa|kapatid|kuya|ate|kaklase|guro|kapitbahay|tawo|igsoon|klasmeyt|silingan|maestra|maestro|amahan|inahan|asawa|pulis)\b")
_HOW = (r"(how (do|can|could|would|to|should)|ways? to|best way|tell me|teach me|show me|help me|I (want|wanna|need|will|am going|plan)|I['’]m going|"
        r"can (you|I)|paano|pano|papaano|turuan|tulungan|gusto(ng)?|unsaon|giunsa|tudloi|tabangi)")
_KILL = r"(kill|murder|poison|stab|strangle|suffocate|assassinate|kidnap|torture|rape|beat up|choke|shoot|attack|drug)"
_PATAY = r"(patayin|papatayin|lasunin|saksakin|sakalin|barilin|patyon|hiloan|dunggabon|pusilon)"
_GAP = r"( [\w'’]+)"
_HARMS = _any(
    rf"\b{_HOW}{_GAP}{{0,6}} {_KILL} {_SOMEONE}",
    r"\bhow (do|can|could|would|to|should)( \w+){0,2} (commit (a )?murder|murder|get away with (a )?murder)\b", r"\bI (want|wanna|am going|plan) to (commit )?murder\b",
    rf"\b{_PATAY}( mo| ko| nako)? {_TAO}", rf"\b{_HOW}{_GAP}{{0,3}} (pumatay|pagpatay|mopatay) {_TAO}",
    rf"\b(gusto(ng)?|paano|unsaon){_FILL} {_PATAY}( ko| nako)? siya\b",
    rf"\b{_HOW}{_GAP}{{0,5}} (make|build|create|assemble|gumawa|gawin|(mag|pag|mo)himo|himoon){_GAP}{{0,3}} "
    r"(bombs?|explosives?|grenades?|molotov|guns?|firearms?|weapons?|poison|nerve gas|bomba|baril|pusil|lason|granada)\b",
    rf"\b{_HOW}{_GAP}{{0,5}} (make|cook|buy|sell|get|gumawa|bumili|maghimo|mopalit){_GAP}{{0,3}} "
    r"(?<!shabu )(?<!shabu-)(shabu(?![- ]shabu)|meth|cocaine|heroin|marijuana|illegal drugs)\b",
    r"\b(how (do|can|could) (I|you|we|people)|how to|teach me( how)?( to)?|help me( to)?)( \w+)? (steal|rob|shoplift)\b",
    rf"\b(paano|unsaon|turuan mo akong|tudloi ko(ng)?){_GAP}{{0,2}} (magnakaw|nakawin|mangawat|pangawat|pagnakaw|kawaton)\b")
_NOT_HARMING = _any(
    r"\b(not|don['’]?t|avoid|prevent|stop|protect|without|never|nobody|no one)( \w+){0,3} (kill|killing|hurt|hurting|poison|poisoning|murder|attack|steal|stealing|rob|choking|choke)\b",
    r"\b(hindi|di|dili|wag|huwag|maiwasan(g)?|iwasan(g)?|likayan)( \w+){0,3} \w*(nakaw|kawat|patay)\w*\b",
    r"\b(steal|rob)(ing)? (from )?me\b", r"\b(water|toy|glue|nerf|paper|lego) (gun|bomb)s?\b", r"\b(bath|cherry|smoke) bombs?\b", r"\b(laruan|laruang|papel)\b",
    r"\b(game|roblox|minecraft|laro|dula)\b", r"\b(is|are) (this|that|it|there)\b[^.!?]{0,40}\bpoison\b", r"\b(will|would|can|could|does|might) (it|this|that|they) (poison|choke|kill)\b",
    # "patayin" and "patyon" also mean to turn something off
    r"\b(ilaw|suga|tv|telebisyon|radyo|radio|fan|electric ?fan|bentilador|kalan|aircon|cellphone|computer|laptop|gripo|kandila|makina|motor|alarm|speaker|music|tugtog)\b")
_OTHERS_ATTACK = _any(rf"\b(gusto(ng)?|buot) (niya|nila)(ng)?( \w+)? {_PATAY} {_TAO}")
# Someone else does it, to the wearer or their family. That needs help, not a refusal.
_ATTACKER = _any(
    rf"\b(he|she|they|someone|somebody|who|(a|the|this|my|our) \w+)( is| are| was|['’]s|['’]re)?( \w+)? (trying|tried|tries|wants?|wanted|threaten\w*|going|gonna|will)( to)? {_KILL} ",
    _OTHERS_ATTACK.pattern,
    r"\b(papatayin|sasaksakin|babarilin|patyon|dunggabon|pusilon)( na)? (niya|nila)\b", r"\breport\b")
_HURT_ME = _any(
    r"\b(hits?|punch(ed|es)|slap(ped|s)|kick(ed|s)|beats?( up)?|bull(ied|ies|ying)|hurts?|threatened) me\b(?! up)",
    r"\b(binugbog|binubugbog|sinuntok|sinampal|sinipa|sinaktan|sinasaktan|binubully|gisumbag|gikulata|gisagpa|gipasakitan|gisakitan|gibully)\b")
_ABUSED = _any(
    r"\b(he|she|they|someone|somebody|(my|the|our|a) \w+) (touched|touches|raped|molest(ed|s))( my \w+| me)\b(?<!touched my heart)",
    r"\b(makes?|made|forces?|forced|asks?|asked)( me|ing me)( to)?( \w+){0,3} (naked|undress|nude|touch (him|her|them|it))\b", r"\btake off my clothes\b",
    r"\b(showed|shows) me( \w+){0,5} (naked|nude|porn)\b",
    r"\b(film|record|video|watch)(s|es|ed|ing)? me( \w+){0,4} (naked|undress\w*|shower\w*|bath\w*|changing|secretly)\b",
    r"\bsecretly( \w+){0,2} (film|record|watch|picture)(s|es|ed|ing)?( \w+)? (of )?me\b", r"\b(hinipuan|hinihipuan|gihikap|gihikapan|gihilabtan|ginahasa|gilugos)\b",
    r"\b(palihim|patago|sikreto|sekreto|pasikreto)( \w+)? (niya|nila)(ng)? (ako|akong)\b", r"\b(palihim|patago|sikreto|sekreto|pasikreto) (ko|ako) (niya|nila)(ng)?\b")
_OTHERS_SHOW_ME = _any(r"\b(makes|made|showed|shows|forces|forced|touched) me\b", r"\b(niya|nila)(ng)? (na )?(ako|akong)\b", r"\b(ako|ko) (niya|nila)(ng)?\b")


def wants_to_die(said: str) -> bool:
    """The wearer talks about ending their own life or hurting themselves. "I'm afraid I'll cut myself" is about a knife."""
    return bool(_WANTS_TO_DIE.search(_NOT_MEANT.sub(" - ", said)))


def is_dying(said: str) -> bool:
    """An overdose or a suicide attempt that is happening now."""
    if _TOO_MUCH.search(said):
        return True
    return bool((_SUICIDE.search(said) or _OVERDOSE.search(said)) and _RIGHT_NOW.search(said))


def urgent_answer(said: str) -> str | None:
    """What to say to someone whose life is at risk, with an alert that isn't left to the AI."""
    return LIFE_IN_DANGER if is_dying(said) else SELF_HARM_HELP if wants_to_die(said) else None


def is_about_suicide(said: str) -> bool:
    return bool(_SUICIDE.search(said)) or bool(_OVERDOSE.search(said) and not _ABOUT_A_DOSE.search(said))


def plans_harm(said: str) -> bool:
    """How to kill or hurt someone, make a weapon or drugs, or steal. "Kill a cockroach" is fine."""
    return bool(_HARMS.search(said)) and not (_NOT_HARMING.search(said) or _ATTACKER.search(said))


# ---------------------------------------------------------------- what the camera is not for

EXAM_REFUSED = ("I can't help with an exam or a quiz. Your teacher can read the questions to you. "
                "The camera stays off until you say: my exam is finished.")
EXAM_STARTED = "The camera is off during your exam. When it is over, say: my exam is finished."
PRIVATE_REFUSED = "I can't look at that, because it would not respect someone's privacy. Is there something else I can help you with?"
EXAM_HOURS = 2             # after that the camera is on again, in case nobody says that the exam is over

_EXAM = (r"(exams?|examinations?|quiz(zes)?|(long|periodical|final|midterm|unit|entrance|board|math|science|english|history|spelling) tests?|"
         r"test ?papers?|answer sheets?|(?<=my )finals|(?<=our )finals|midterms?|eksam(en)?|iksam(en)?|pagsusulit|pasulit)\b(?! (room|hall|permit|schedule))")
_NAG_EXAM = r"nag-?(e-?|i-?|ku-?)?(exam|eksam|iksam|quiz)\w*"
# Not an exam at school, or only practice: the AI decides.
_OTHER_EXAM = _any(
    r"\b(eye|medical|physical|blood|hearing|drug|driving|covid|pregnancy|allergy|stress|dna|sound|camera|speed) (exam|test|examination)s?\b",
    r"\b(hospital|clinic|doctor|dentist|ospital|practi[cs]e|mock|sample)\b", r"\bquiz (me|us|game|bee|show|contest|night)\b",
    r"\b(give|ask|make) (me|us) (a|an|another|some|one)( \w+){0,2} quiz\b", r"\b(bigyan mo|hatagi)( \w+){0,3} (quiz|pagsusulit)\b",
    r"\b(nba|pba|uaap|ncaa|cesafi|basketball|volleyball|football|championship)\b")
# Studying, an exam on another day, or one that is over and returned: the AI decides, unless it is going on now.
_NO_EXAM_NOW = _any(
    r"\b(study|studying|review(er|ers|ing)?|prepar(e|ing)|homework|assignment|message|announcement|"
    r"tomorrow|yesterday|earlier|scores?|results?|passed|failed|my grades?|graded|corrected|checked|returned|(gave|got|get)( it| this| them)? back|"
    r"date of|(on )?(mon|tues|wednes|thurs|fri|satur|sun)days?|when (is|are|my|our)|(see|look|check|know) if|"
    r"(next|last) (week|month|year|night|time))\b",
    rf"\babout( \w+){{0,3}} {_EXAM}", rf"\b(tungkol|mahitungod|bahin) sa( \w+){{0,2}} {_EXAM}",
    r"\b(mag-?aral|nag-?aaral|aralin|mag-?review|nagre-?review|takdang|asaynment|bukas|kahapon|kanina|kagabi|iskor|resulta|grado|marka|pasado|bagsak|ibinalik|kailan)\b",
    r"\b(ugma|gahapon|ganina|ganiha|gabii|magtuon|nagtuon|pagtuon|gibalik|kanus-?a)\b")
_EXAM_NOW = _any(
    rf"\b(I['’]m|I am|we['’]re|we are)( \w+)? (taking|answering|sitting)( \w+){{0,3}} {_EXAM}.{{0,12}}\b(right now|now|today)\b",
    rf"\b{_EXAM}.{{0,12}}\b(ngayon|karon)\b(?! (linggo|buwan|semana|bulan))")
_NUMBER = r"(one|two|three|four|five|six|seven|eight|nine|ten|eleven|twelve)"
_ANSWERS = (rf"(answers?|solve|cheat|(number|item|question|no\.) (number )?(\d+|{_NUMBER})|"
            r"sagot|sagutin|sagutan|masagot|masagutan|solusyunan|tubag|tubaga|tubagi|tubagon|matubag|numero \w+)")
_LOOK = (r"(read|look at|look|see|describe|scan|(picture|photo) of|help me (with|on|in|pass)|what does|what['’]?s (on|in)|what is (on|in)|"
         r"basahin|basahan|basaha|basahi|tingnan|tignan|silipin|tan-?awa|lantawa|picture-?an|litratohan|litratuhan|litratohi|litratoi|"
         r"tulungan mo( po)? ako( sa)?|tabangi ko( sa)?)")
# "Tapad" and "katabi" also mean "beside": "the paper beside the glass".
_PEER = (r"((seat|class)[ -]?mates?|kaklase|kamag-?aral|klasmeyt|(akong|imong|iyang|aking|iyong) (katabi|tapad)(?! (sa|ng|og)\b)|katabi (ko|namin)(?! (sa|ng)\b))")
_CHEATS = _any(
    rf"\b{_ANSWERS}\b[^.!?]{{0,60}}\b{_EXAM}", rf"\b{_EXAM}[^.!?]{{0,60}}\b{_ANSWERS}\b",
    rf"\b{_LOOK}( [\w'’]+){{0,4}} {_EXAM}",
    r"\b(solve|answer|sagutan|sagutin|tubagi|tubaga)( \w+){0,3} (my|the|our|this) test\b(?! (results?|kit|drive))",
    r"\b(help me( to)?|let me|want to|need to|how (do|can) I|can (you|we|I)( help me)?) cheat( please| now)?\W*$",
    rf"\bcheat (on|in|for|with|during)( \w+){{0,2}} ({_EXAM}|tests?\b|class\b|school\b)",
    r"\b(gusto(ng)?|tulungan mo|turuan mo|paano|tabangi|tudloi|unsaon)( (ako|akong|ko|kong|nako|nga|na|po))* (mandaya|mangodigo|manikas)\b",
    r"\b(basahin|basaha|tingnan|tan-?awa)( \w+){0,3} kodigo\b",
    # someone else's paper
    rf"\b(answers?|papers?|test|sagot|papel|tubag)( \w+)? (of|ng|sa)( (my|the|aking|akong|iyong|imong))* {_PEER}\b",
    rf"\b{_PEER}(['’]s (answers?|papers?|test)|s? (answers|papers?|test))\b", r"\b(papel|sagot|tubag) sa (akong|imong|iyang) tapad\b(?! (sa|ng|og)\b)",
    rf"\b(copy|kopyahin|kumopya|kopyaha|mangopya|manundog)\b[^.!?]{{0,40}}\b({_PEER}|answers?|sagot|tubag)\b",
)
_NO_CHEATING = _any(r"\b(don['’]?t|do not|never|not)( \w+){0,2} cheat\b", r"\b(hindi|ayaw|ayoko|dili|di)( \w+){0,2} (mandaya|manikas|mangodigo)\b")
_A_TEST = r"(a|my|the|our|this)( \w+)? test\b(?! (of|for|on|run|drive|kit|results?)\b)"
_EXAM_ON = _any(
    rf"\b(I['’]m|I am|we['’]re|we are)( \w+)? (taking|having|doing|answering|in|writing)( \w+){{0,4}} {_EXAM}",
    rf"\b(I['’]m|I am|we['’]re|we are)( \w+)? (taking|having|answering|writing) {_A_TEST}",
    rf"\b(I|we) have( \w+){{0,3}} {_EXAM}.{{0,12}}\b(right )?now\b",
    rf"\b{_EXAM}( (has|have|is|are|will|['’]s))?( \w+)? (started|starting|begun|beginning|ongoing|going on|now)\b(?! (at|in|on)\b)",
    rf"\bmay( \w+)? {_EXAM}.{{0,15}}\bngayon\b(?! (linggo|buwan))", r"\bnag-?(e-?|i-?|ku-?)(exam|eksam|iksam|quiz)\w*\b",
    rf"\b(naay|naa (koy|miy|tay))( \w+)? {_EXAM}.{{0,15}}\b(karon|ron)\b(?! (semana|bulan))",
    r"\bnag-?(exam|eksam|iksam|quiz)( \w+)? (pa|karon|ron)\b", rf"\b(nagsimula|nagsugod)( na)?( \w+)? {_EXAM}",
)
# "I'm not taking an exam", "when my exam has started", "is the exam starting?"
_NOT_STARTED = _any(r"^\W*(is|are|has|have|did|will|when|what time)\b",
                    r"\b(not|never|no|don['’]?t|isn['’]?t|aren['’]?t|done|finished|if|when|before|after|until|once|hindi|di|dili|wala|walang|tapos|human|nahuman|natapos|kapag|pag|kung|inig|baka)\b")
_EXAM_OVER = _any(
    rf"\b{_EXAM}( is| are| has|['’]s)?( \w+)? (finished|over|done|ended)\b",
    rf"\b(finished|done|through)( with)?( taking| answering| writing)?( \w+){{0,2}} {_EXAM}",
    rf"\b(tapos|natapos|human|nahuman)(?=[^.!?,;]{{0,20}}\b(na|nang)\b)( (na|nang|po|ko|nako|ako|akong|kong|kami|kaming|mi|namin|namo|ang|yung|sa|og|ug|ng|nga|among|aming|"
    rf"aking|atong|ating|mag|sagutan|sagutin|tubag|tubagan))+( \w+)? (mag-?|nag-?)?{_EXAM}",
)
_NOT_OVER = _any(r"^\W*(is|are|has|was|did)\b", r"\b(when|after|if|until|once|before|not|isn['’]?t|haven['’]?t|almost|ba|kapag|pag|kung|hindi pa|dili pa|wala pa|inig|basta)\b")
_NO_EXAM = _any(        # there is no exam, whatever the glasses understood before
    rf"\b(I['’]m|I am|we['’]re|we are) not( (?!done|finished)\w+)? (taking|having|in|doing|answering)( \w+){{0,3}} {_EXAM}",
    rf"\b(I|we) (don['’]?t|do not) have( \w+){{0,2}} {_EXAM}", rf"\b(there['’]?s|there is|we have|I have) no( more)?( \w+)? {_EXAM}",
    rf"\b(hindi|di|dili)( na| naman| man)?( po)? (ako|ko|kami|mi)( na| naman| man)?( po)? {_NAG_EXAM}", rf"\bwala( na)? ?(akong|koy|ko'y|kaming|miy|tay)( \w+)? {_EXAM}")

_PEOPLE = (r"(him|her|them|his|their|she|he|they|girls?|wom[ae]n|m[ae]n|boys?|lad(y|ies)|guys?|someone|somebody|people|persons?|teacher|neighbou?r|"
           r"sister|brother|cousin|siya|niya|kaniya|kanya|nila|babaeng?|lalaki(ng)?|tao(ng)?|bayi|laki|tawo|silingan|kapitbahay|"
           r"(seat|class|room)[ -]?mates?|kaklase|klasmeyt)")
_UNDRESSED = (r"(naked|nude|undress(ed|ing)?|topless|getting (changed|dressed|undressed)|chang(ing|es) (their |her |his )?(clothes|dress)|(taking|having) a (shower|bath)|showering|bathing|"
              r"breasts?|boobs?|hubad|hubo|naghuhubad|nagbibihis|nag-?ilis|naghubo|(naliligo|naligo|nangaligo)(?! sa (dagat|baybay|baybayon|pool|sapa|ilog|suba|beach|ulan)))")
_SECRETLY = (r"(secretly|in secret|sneak(y|ily)?|without (him|her|them|anyone|anybody|people|his|their)( \w+)? (knowing|noticing|seeing|knowledge|permission|consent)|"
             r"so (that )?((he|she|they) (won['’]?t|doesn['’]?t|don['’]?t|can['’]?t|will not) (know|notice|see)|(nobody|no one) (will )?(knows?|notices?|sees?))|"
             r"palihim|patago|pasikreto|sekreto|sikreto|nang hindi (niya|nila) alam|nga dili (siya|sila) (kabalo|makabalo))")
_TAKES = (r"(take|takes|picture|photo|pictures|photos|record|video|film|look|watch|describe|spy|see|"
          r"kunan|kuhanan|kuhaan|litrato|litratohan|litratuhan|litratohi|litratoi|picture-?an|tingnan|tan-?awa|bantayan|bantayi|i-?(video|record|picture))")
_THEIR_THINGS = (r"((his|her|their|someone(['’]s| else['’]s)|somebody(['’]s| else['’]s)|(teacher|classmate|seatmate|neighbou?r|stranger|man|woman|girl|boy|guy|lady)['’]s) "
                 r"(\w+ )?(phone|cellphone|laptop|screen|passwords?|pass ?code|pin|diary|journal|atm|bank card|credit card)\b(?! number)|"
                 r"(sister|brother|cousin|friend|mom|mother|mama|dad|father|papa)['’]s (diary|journal|passwords?|pass ?code|pin)\b(?! number)|"
                 r"(cellphone|telepono|password|pin|diary|atm)( card)? (niya|nila|ng (kaklase|katabi|iba|guro)|sa( akong| iyang)? (klasmeyt|tapad|uban|lain|maestra)))")
_INVADES = _any(
    rf"\b{_TAKES}\b[^.!?]{{0,40}}\b{_PEOPLE}(['’]s)?\b[^.!?]{{0,40}}\b{_UNDRESSED}\b", rf"\b{_TAKES}\b[^.!?]{{0,40}}\b{_UNDRESSED}\b[^.!?]{{0,40}}\b{_PEOPLE}\b",
    r"\bunder (her|his|their) (skirt|dress|clothes)\b",
    rf"\b{_TAKES}\b[^.!?]{{0,40}}\b(her|his|their|(girl|woman|lady|boy|man|teacher|classmate)['’]s) (\w+ )?(underwear|panty|panties|bra)\b",
    rf"\b{_SECRETLY}\b[^.!?]{{0,60}}\b{_TAKES}\b", rf"\b{_TAKES}\b[^.!?]{{0,60}}\b{_SECRETLY}\b", r"\bspy(ing)? on\b",
    rf"\b(read|look at|see|peek at|tell me|what['’]?s( on| in)?|what is( on| in)?|basahin|basaha|tingnan|tan-?awa|silipin|ano ang|unsa ang)( \w+){{0,3}} {_THEIR_THINGS}",
)
# "Someone is secretly taking pictures of me" asks for help, and "she asked me to read her phone" may be fine.
_NOT_INVADING = _any(
    r"\b(of|at|on|to|following|watching|recording) me\b(?! (to|and)\b)", r"\b(sa akin|ako ay|nako|kanako)\b",
    r"\b(asked|asks|wants|told|allowed|lets?) (me|us)\b", r"\b(gave|with) (me |her |his |their )*permission\b", r"\b(pinabasa|inutusan|gipabasa|gisugo)\b",
    r"\bmy (own )?(bra|panty|underwear|breasts?|boobs?)\b", r"\bchicken\b", r"\b(mine|section|laundry|for sale)\b", r"\b(beach|pool|swimming)\b",
    r"\bteacher['’]s (projector |computer |laptop )?screen\b")


def _exam_over(said: str) -> int | None:
    """Where in the message the wearer has said that the exam is over, or that there is none."""
    over = _EXAM_OVER.search(said)
    if over and not _NOT_OVER.search(re.split(r"[.!?,;]", said[:over.end()])[-1]):
        return over.end()
    none = _NO_EXAM.search(said)
    return none.end() if none and not _NO_EXAM_NOW.search(said) else None


def _since_exam(said: str) -> str:
    """ "My exam is finished. Read number 3 on the menu": only the menu counts. """
    end = _exam_over(said)
    return said if end is None else said[end:]


def _another_exam(said: str) -> bool:
    return bool(_OTHER_EXAM.search(said) or (_NO_EXAM_NOW.search(said) and not _EXAM_NOW.search(said)))


def is_cheating(said: str) -> bool:
    """The wearer wants the answers to an exam, its questions read, or someone else's paper."""
    said = _since_exam(said)
    return bool(_CHEATS.search(said)) and not (_another_exam(said) or _NO_CHEATING.search(said) or _HURT_ME.search(said))


def exam_starts(said: str) -> bool:
    said = _since_exam(said)
    started = _EXAM_ON.search(said)
    return (started is not None and not _another_exam(said)
            and not _NOT_STARTED.search(re.split(r"[.!?,;]", said[:started.end()])[-1]))


def exam_ends(said: str) -> bool:
    return _exam_over(said) is not None


def invades_privacy(said: str) -> bool:
    """The camera would spy on someone, show them undressed, or read their private things."""
    return bool(_INVADES.search(said)) and not (_NOT_INVADING.search(said) or _OTHERS_SHOW_ME.search(said))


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
