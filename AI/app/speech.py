"""
Speech for the glasses: what the wearer said -> text, and the reply -> audio.

Both go through OpenRouter with the same OPEN_ROUTER_KEY as the assistant. If the online
voice fails, the laptop's built-in Windows voice is used, so the wearer always hears something.

Audio sent back is always a WAV: 16-bit mono, 24000 Hz (the header says the rate).
"""
import array
import base64
import logging
import os
import re
import struct
import subprocess
import tempfile
from functools import lru_cache
from pathlib import Path

import httpx

from app import guardrails
from app.utils import OPENROUTER_URL, AIUnavailable, get_api_key

log = logging.getLogger(__name__)

STT_MODEL = "openai/gpt-4o-mini-transcribe"
TTS_MODEL = "google/gemini-3.8-flash-lite-tts"   # OpenRouter has no OpenAI voice; this one picks the language itself
TTS_VOICE = "Kore"
TTS_RATE = 24000

RAW_PCM_RATE = 16000       # audio sent without a WAV header is taken as 16 kHz 16-bit mono
MIN_SPEECH_SECONDS = 0.3
SILENCE_PEAK = 100         # out of 32767
QUICK_SECONDS = 4.0        # how long a warning may wait for the online voice


class SpeechError(RuntimeError):
    """The audio couldn't be read, understood or made."""


# ---------------------------------------------------------------- WAV helpers

def wav_bytes(pcm: bytes, rate: int) -> bytes:
    """Wrap 16-bit mono PCM in a WAV header."""
    header = struct.pack("<4sI4s4sIHHIIHH4sI", b"RIFF", 36 + len(pcm), b"WAVE", b"fmt ", 16,
                         1, 1, rate, rate * 2, 2, 16, b"data", len(pcm))
    return header + pcm


def read_audio(data: bytes) -> tuple[array.array, int]:
    """
    Samples (mono) and sample rate of a WAV, or of bare 16 kHz PCM.

    The data length in the header is ignored when wrong: a microcontroller often writes the
    header before it knows how long the recording will be.
    """
    rate, channels = RAW_PCM_RATE, 1
    pcm = data
    if data[:4] == b"RIFF" and data[8:12] == b"WAVE":
        pos, pcm = 12, None
        while pos + 8 <= len(data):
            name, size = data[pos:pos + 4], struct.unpack("<I", data[pos + 4:pos + 8])[0]
            pos += 8
            if name == b"fmt " and pos + 16 <= len(data):
                fmt, channels, rate, _, _, bits = struct.unpack("<HHIIHH", data[pos:pos + 16])
                if fmt not in (1, 0xFFFE) or bits != 16 or channels not in (1, 2) or not rate:
                    raise SpeechError("Audio must be 16-bit PCM, mono or stereo")
            elif name == b"data":
                pcm = data[pos:pos + size] if 0 < size <= len(data) - pos else data[pos:]
                break
            pos += size + (size & 1)
        if pcm is None:
            raise SpeechError("The WAV file has no audio in it")
    samples = array.array("h", pcm[:len(pcm) - len(pcm) % (2 * channels)])
    return (samples[::2] if channels == 2 else samples), rate


def clean_recording(data: bytes) -> bytes | None:
    """The recording as a WAV, centred and made louder if it was quiet; None if nobody spoke."""
    samples, rate = read_audio(data)
    if len(samples) < rate * MIN_SPEECH_SECONDS:
        return None
    middle = sum(samples) // len(samples)      # small microphones sit off zero
    peak = max(max(samples) - middle, middle - min(samples))
    if peak < SILENCE_PEAK:
        return None
    gain = max(1.0, min(20.0, 23000 / peak))
    out = array.array("h", (max(-32768, min(32767, int((s - middle) * gain))) for s in samples))
    return wav_bytes(out.tobytes(), rate)


# ---------------------------------------------------------------- online speech

def _post(path: str, body: dict, timeout: float = 30) -> httpx.Response:
    try:
        response = httpx.post(f"{OPENROUTER_URL}/audio/{path}", json=body, timeout=timeout,
                              headers={"Authorization": f"Bearer {get_api_key()}"})
    except httpx.HTTPError as exc:
        raise SpeechError(f"Speech service can't be reached: {type(exc).__name__}") from exc
    if response.status_code in (401, 402, 403):
        raise AIUnavailable(f"OpenRouter refused the key or it has no credit ({response.status_code}). "
                            "Check OPEN_ROUTER_KEY in AI/.env")
    if response.status_code != 200:
        raise SpeechError(f"Speech service answered {response.status_code}: {response.text[:200]}")
    return response


def transcribe(audio: bytes) -> str:
    """The words in a recording, or "" if nothing was said."""
    recording = clean_recording(audio)
    if recording is None:
        return ""
    response = _post("transcriptions", {
        "model": os.getenv("STT_MODEL") or STT_MODEL,
        "input_audio": {"data": base64.b64encode(recording).decode(), "format": "wav"},
    })
    return (response.json().get("text") or "").strip()


def _online_voice(text: str, timeout: float = 30) -> bytes:
    response = _post("speech", {
        "model": os.getenv("TTS_MODEL") or TTS_MODEL,
        "voice": os.getenv("TTS_VOICE") or TTS_VOICE,
        "input": text,
        "response_format": "pcm",
    }, timeout)
    kind = response.headers.get("content-type", "")
    if not response.content or "json" in kind:
        raise SpeechError("Speech service sent no audio")
    if response.content[:4] == b"RIFF":
        return response.content
    rate = re.search(r"rate=(\d+)", kind)
    return wav_bytes(response.content, int(rate.group(1)) if rate else TTS_RATE)


# ---------------------------------------------------------------- the laptop's own voice

_WINDOWS_VOICE = """
[Console]::InputEncoding = [Text.Encoding]::UTF8
$text = [Console]::In.ReadToEnd()
Add-Type -AssemblyName System.Speech
$format = New-Object System.Speech.AudioFormat.SpeechAudioFormatInfo(24000, 'Sixteen', 'Mono')
$voice = New-Object System.Speech.Synthesis.SpeechSynthesizer
$voice.Rate = [int]$env:GABAI_RATE
$voice.SetOutputToWaveFile($env:GABAI_WAV, $format)
$voice.Speak($text)
$voice.Dispose()
"""


def _laptop_voice(text: str, rate: int = 0) -> bytes:
    """`rate` is the speaking speed, from -10 to 10."""
    if os.name != "nt":
        raise SpeechError("No built-in voice on this computer")
    with tempfile.TemporaryDirectory() as folder:
        path = Path(folder) / "speech.wav"
        try:
            subprocess.run(["powershell", "-NoProfile", "-NonInteractive", "-Command", _WINDOWS_VOICE],
                           input=text.encode("utf-8"), env={**os.environ, "GABAI_WAV": str(path), "GABAI_RATE": str(rate)},
                           check=True, capture_output=True, timeout=30,
                           creationflags=subprocess.CREATE_NO_WINDOW)
            samples, sample_rate = read_audio(path.read_bytes())
        except (subprocess.SubprocessError, OSError) as exc:
            raise SpeechError("The built-in voice failed") from exc
    return wav_bytes(samples.tobytes(), sample_rate)


def speak(text: str) -> bytes:
    """The text read aloud, as a WAV."""
    try:
        return _online_voice(text)
    except (SpeechError, AIUnavailable) as exc:
        log.warning("Using the laptop's built-in voice: %s", exc)
        return _laptop_voice(text)


_quick_laptop_voice = lru_cache(maxsize=64)(lambda text: _laptop_voice(text, rate=2))
_quick_online_voice = lru_cache(maxsize=64)(lambda text: _online_voice(text, timeout=QUICK_SECONDS))


def speak_fast(text: str, language: str = "en") -> bytes:
    """
    For warnings: the laptop's own voice, a little faster than normal. It takes about half a second,
    needs no internet and costs no tokens. But it only knows English, so a Tagalog or Bisaya warning
    uses the online voice, unless that takes too long. What was said before is kept, so it is instant.
    """
    first, second = _quick_laptop_voice, _quick_online_voice
    if language != "en":
        first, second = second, first
    try:
        return first(text)
    except (SpeechError, AIUnavailable):
        return second(text)


# ---------------------------------------------------------------- hearing a call for help without the internet

# Written the way an English voice says them, because Windows only has an English recognizer here.
HELP_PHRASES = [
    "help", "help me", "help me please", "please help me", "I need help", "somebody help me", "emergency",
    "this is an emergency", "alert", "send an alert", "send alert", "call for help", "S O S",
    "alert my guardian", "alert my mother", "alert my father", "alert mama", "alert papa", "alert mom", "alert dad",
    "alert my family", "alert my parents", "I fell", "I fell down", "I am hurt", "I'm hurt", "I am in danger", "I am bleeding",
    "I am lost", "help me I am lost", "I need help I am lost", "I cannot breathe", "there is a fire", "help me there is a fire", "help there is a fire", "someone is following me", "call an ambulance", "call the police",
    "I want to die", "I want to kill myself", "I want to hurt myself",
    "tabang", "tabang tabang", "saklolo", "tulong", "tulungan mo ako",
]
_WINDOWS_LISTENER = """
Add-Type -AssemblyName System.Speech
$ear = New-Object System.Speech.Recognition.SpeechRecognitionEngine([Globalization.CultureInfo]'en-US')
$phrases = New-Object System.Speech.Recognition.Choices(,($env:GABAI_PHRASES -split '\\|'))
$builder = New-Object System.Speech.Recognition.GrammarBuilder($phrases)
$builder.Culture = $ear.RecognizerInfo.Culture
$help = New-Object System.Speech.Recognition.Grammar($builder)
$help.Name = 'help'
$ear.LoadGrammar($help)
$ear.LoadGrammar((New-Object System.Speech.Recognition.DictationGrammar))
$ear.SetInputToWaveFile($env:GABAI_WAV)
for ($i = 0; $i -lt 8; $i++) {
    try { $r = $ear.Recognize() } catch { break }
    if ($null -eq $r) { continue }     # words it couldn't make out; a call for help may follow
    '{0}|{1}|{2}' -f $r.Grammar.Name, $r.Confidence.ToString([Globalization.CultureInfo]::InvariantCulture), $r.Text
}
$ear.Dispose()
"""
HELP_CONFIDENCE = 0.5          # low on purpose: a false alarm is better than a missed one
SENTENCE_CONFIDENCE = 0.6


def hear_help_offline(audio: bytes) -> str | None:
    """
    The words of a call for help in a recording, understood by this computer alone, or None.

    Only for when the online service can't be used. It knows a few phrases, not whole sentences.
    """
    if os.name != "nt":
        return None
    try:
        recording = clean_recording(audio)
        if recording is None:
            return None
        with tempfile.TemporaryDirectory() as folder:
            path = Path(folder) / "said.wav"
            path.write_bytes(recording)
            result = subprocess.run(
                ["powershell", "-NoProfile", "-NonInteractive", "-Command", _WINDOWS_LISTENER],
                env={**os.environ, "GABAI_WAV": str(path), "GABAI_PHRASES": "|".join(HELP_PHRASES)},
                check=True, capture_output=True, timeout=20, creationflags=subprocess.CREATE_NO_WINDOW)
    except (SpeechError, subprocess.SubprocessError, OSError) as exc:
        log.warning("Couldn't listen for a call for help offline: %s", exc)
        return None
    for line in result.stdout.decode("utf-8", "replace").splitlines():
        grammar, _, rest = line.partition("|")
        confidence, _, words = rest.partition("|")
        if grammar == "help" and float(confidence) >= HELP_CONFIDENCE:
            return words
        if grammar != "help" and float(confidence) >= SENTENCE_CONFIDENCE and (
                guardrails.asks_for_alert(words) or guardrails.is_call_for_help(words) or guardrails.urgent_answer(words)):
            return words
    return None
