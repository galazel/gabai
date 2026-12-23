"""
Pretend to be the glasses, to try the server without any hardware.

Start the server first, pair the code in the app, then from the AI folder:

    .venv\\Scripts\\python simulate_glasses.py --code GABAI-7F3K2
    .venv\\Scripts\\python simulate_glasses.py --code GABAI-7F3K2 --say "What is this?" --image photo.jpg

Without --say it keeps running: type what the wearer would say, and it announces new messages
and reminders by itself. The laptop's voice speaks your words, so the whole path is tested:
recording -> text -> assistant -> spoken reply.
"""
import argparse
import os
import sys
import threading
import time
import winsound
from pathlib import Path
from urllib.parse import unquote

import httpx

from app.speech import _laptop_voice

HELP = """Type what the wearer says and press Enter. Also:
  /image photo.jpg   send this picture with every question (/image alone: none)
  /repeat            the repeat button
  /sos folder        the emergency button, then the JPEGs in this folder as its live photo
                     (/sos alone: the /image picture, or none)
  /walk folder       turn walking mode on and send the JPEGs in this folder one by one, as if
                     walking (/walk alone: off). Saying "start walking mode" works too; it
                     then sends the /image picture
  /at 10.3236 123.9420   the GPS position, sent with everything from now on
  /quit"""


class FakeGlasses:
    def __init__(self, url: str, code: str, quiet: bool):
        key = os.getenv("DEVICE_API_KEY")
        self.http = httpx.Client(base_url=url, timeout=120, headers={"X-Device-Key": key} if key else {})
        self.device, self.assistant = f"/api/devices/{code}", f"/api/ai_conversations/{code}"
        self.quiet = quiet
        self.busy = threading.Lock()      # like the real glasses: one thing at a time
        self.walking, self.look_seconds = False, 3
        self.pictures: list[Path] = []    # what the camera "sees" while walking
        self.position: dict[str, float] = {}     # what the GPS says; empty = no fix

    def status(self) -> httpx.Response:
        return self.http.post(self.device + "/status", json={"battery_level": 87, **self.position})

    def move(self, where: str) -> None:
        try:
            latitude, longitude = (float(n) for n in where.replace(",", " ").split())
        except ValueError:
            print("  use: /at LATITUDE LONGITUDE, for example /at 10.3236 123.9420")
            return
        before, self.position = self.position, {"latitude": latitude, "longitude": longitude}
        with self.busy:
            response = self.status()
        if response.status_code != 200:
            self.position = before
        print(f"  position sent ({response.status_code})")

    def note(self, response: httpx.Response) -> None:
        """Every reply says whether walking mode is on."""
        on = response.headers.get("x-walking", str(int(self.walking))) == "1"
        self.look_seconds = int(response.headers.get("x-look-seconds", self.look_seconds))
        if on != self.walking:
            self.walking = on
            print(f"\n  (walking mode {'on' if on else 'off'})")
            if on and not self.pictures:
                print("  (no pictures to send: use /walk folder or /image photo.jpg)")

    def walk(self, folder: str | None) -> None:
        pictures = sorted(Path(folder).glob("*.jpg")) if folder else []
        if folder and not pictures:
            print("  no .jpg pictures in that folder")
            return
        self.pictures = pictures
        with self.busy:
            self.note(self.http.post(self.assistant + "/walking", json={"on": bool(folder)}))

    def look(self) -> None:
        """Walking mode: a picture every few seconds, the next only after the last is answered."""
        step = 0
        while True:
            time.sleep(self.look_seconds)
            if not self.walking or not self.pictures:
                continue
            picture = self.pictures[step % len(self.pictures)]
            step += 1
            try:
                with self.busy:
                    started = time.time()
                    response = self.http.post(self.assistant + "/look",
                                              files={"image": (picture.name, picture.read_bytes(), "image/jpeg")})
                    print(f"\n  looked at {picture.name} ({time.time() - started:.1f} s)"
                          + (": nothing to say" if response.status_code == 204 else ""))
                    self.play(response)
            except (httpx.HTTPError, OSError) as exc:
                print(f"  [picture not checked: {type(exc).__name__}. Real glasses must beep here]")

    def play(self, response: httpx.Response) -> None:
        self.note(response)
        if response.status_code == 204:
            return
        if response.status_code != 200:
            print(f"  [server said {response.status_code}] {response.text[:300]}")
            return
        head = response.headers
        if "x-transcript" in head:
            print(f"  heard:   {unquote(head['x-transcript'])}")
        print(f"  glasses: {unquote(head.get('x-reply', '(repeat)'))}   [volume {head['x-volume']}]")
        if "x-error" in head:
            print(f"  problem: {unquote(head['x-error'])}")
        if not self.quiet:
            winsound.PlaySound(response.content, winsound.SND_MEMORY)

    def ask(self, words: str | None, image: str | None) -> None:
        files = {}
        if words:
            files["audio"] = ("question.wav", _laptop_voice(words), "audio/wav")
        if image:
            files["image"] = ("photo.jpg", Path(image).read_bytes(), "image/jpeg")
        with self.busy:
            started = time.time()
            response = self.http.post(self.assistant + "/voice", files=files, data=self.position)
            print(f"  ({time.time() - started:.1f} s)")
            self.play(response)

    def sos(self, folder: str | None, image: str | None) -> None:
        pictures = sorted(Path(folder).glob("*.jpg"))[:20] if folder else [Path(image)] if image else []
        frames = [("frames", (p.name, p.read_bytes(), "image/jpeg")) for p in pictures]
        with self.busy:
            # The alert goes first and alone: pictures must never delay it.
            r = self.http.post(self.device + "/alerts", json={"title": "Emergency button pressed", **self.position})
            print(f"  alert sent ({r.status_code})")
            if r.status_code != 201 or not frames:
                return
            r = self.http.post(f"{self.device}/alerts/{r.json()['alert_id']}/live-photo", files=frames)
            print(f"  live photo sent ({r.status_code}): {r.text[:200]}")

    def poll(self) -> None:
        last_status, wait, idle = 0.0, 5, "0"
        while True:
            try:
                with self.busy:
                    if time.time() - last_status > 60:
                        self.status()
                        last_status = time.time()
                    response = self.http.get(self.assistant + "/announcement")
                    if response.status_code == 200:
                        print()
                        self.play(response)
                    self.note(response)
                    wait = int(response.headers.get("x-check-seconds", 5))
                    if response.headers.get("x-idle", "0") != idle:
                        idle = response.headers.get("x-idle", "0")
                        print("\n  (idle: quiet for two minutes)" if idle == "1" else "\n  (awake)")
            except httpx.HTTPError as exc:
                print(f"  [no connection: {type(exc).__name__}]")
            time.sleep(wait)


def main() -> None:
    parser = argparse.ArgumentParser(description="Pretend to be the glasses.")
    parser.add_argument("--code", required=True, help="the code paired in the app")
    parser.add_argument("--url", default="http://localhost:8000")
    parser.add_argument("--say", help="ask one thing and stop")
    parser.add_argument("--image", help="picture to send with the question")
    parser.add_argument("--quiet", action="store_true", help="print replies without playing them")
    args = parser.parse_args()
    glasses = FakeGlasses(args.url, args.code, args.quiet)

    try:
        status = glasses.status()
    except httpx.HTTPError as exc:
        sys.exit(f"Can't reach the server at {args.url}: {exc}")
    if status.status_code != 200:
        sys.exit(f"The server refused the glasses ({status.status_code}): {status.text}")

    if args.say or args.image:
        glasses.ask(args.say, args.image)
        return

    print(HELP)
    threading.Thread(target=glasses.poll, daemon=True).start()
    threading.Thread(target=glasses.look, daemon=True).start()
    image = None
    while True:
        try:
            line = input("> ").strip()
        except (EOFError, KeyboardInterrupt):
            return
        if line == "/quit":
            return
        try:
            if line.startswith("/image"):
                image = line[6:].strip().strip('"') or None
                glasses.pictures = [Path(image)] if image else []
                print(f"  picture: {image or 'none'}")
            elif line == "/repeat":
                glasses.play(glasses.http.get(glasses.assistant + "/repeat"))
            elif line.split(" ")[0] == "/sos":
                glasses.sos(line[4:].strip().strip('"') or None, image)
            elif line.split(" ")[0] == "/walk":
                glasses.walk(line[5:].strip().strip('"') or None)
            elif line.split(" ")[0] == "/at":
                glasses.move(line[3:])
            elif line:
                glasses.ask(line, image)
        except (httpx.HTTPError, OSError) as exc:
            print(f"  [failed: {exc}]")


if __name__ == "__main__":
    main()
