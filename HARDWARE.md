# GABAI glasses: hardware guide

**Building the glasses?** Follow [BUILD_GLASSES.md](BUILD_GLASSES.md), step by step. This file has the details behind it.

## What the system does

GABAI helps a blind person in everyday life and keeps their guardian informed. The wearer holds a button and
talks; the glasses record the voice, take a picture and speak the answer. They can ask "What is this?", have signs
and money read out, ask what is ahead, hear and answer the guardian's messages, ask for directions and the weather,
set reminders, and call for help. In an emergency the guardian's phone shows a notification, a short live photo,
the AI's explanation of it, and the place on a map.

The ESP32 only records, takes pictures, plays sound and reads buttons. The server on the laptop
does the listening, thinking and speaking.

```
glasses (ESP32) --Wi-Fi--> laptop (AI folder, port 8000) --internet--> AI
                                   |
                                   +--Wi-Fi--> guardian's phone (Gabai app)
```

## Hardware list

| Qty | Part | For | Needed |
|---|---|---|---|
| 1 | Seeed XIAO ESP32-S3 **Sense**, with its Wi-Fi antenna | Main board; camera, microphone and PSRAM are included | Yes |
| 1 | MAX98357A I2S amplifier | Drives the speaker | Yes |
| 1 | Small speaker, 8 ohm, 1-3 W (4 ohm can take too much power from 3V3) | Spoken replies | Yes |
| 2 | Push buttons (momentary) | Talk, and Repeat/Emergency | Yes |
| 1 | 3.7 V LiPo battery with a protection circuit; 500 mAh or more, as big as the frame can carry | Power; the XIAO charges it over USB-C | Yes |
| 1 | Small slide switch, on the battery's + wire | Turning the glasses off. It must be on to charge | Yes |
| 2 | 220k resistors | Measuring the battery | For the battery level |
| 1 | GPS module with serial (UART) output, 3.3 V, e.g. NEO-6M | Location, live map, trips, directions | For anything with location |
| 1 | Printed QR label with the glasses code, e.g. `GABAI-7F3K2` | Pairing with the app | Yes; the code can also be typed |
| 1 | LED with its resistor | Blinks while looking for the Wi-Fi, stays on when connected. The board has its own charging light | Yes |
| 1 set | Hook-up wires and connectors, heat-shrink | Connecting it | Yes |
| 1 | 3D-printed eyeglasses frame | Holds everything | Yes |

For the charging case:

| Qty | Part | For |
|---|---|---|
| 2 | Pogo pin charging modules | Contacts between the case and the glasses |
| 5 | 1N5817 Schottky diodes | Keep USB and pogo-pin power from feeding back into each other |
| 1 | Protected 18650 Li-ion battery with holder | Stores energy in the case |
| 1 | IP5306 power bank charging module | Charges the case battery and supplies 5V to the pogo pins |
| 1 | 6V solar panel | Backup charging |
| 1 | 5V 2A solar regulator | Steady 5V from the panel |
| 1 | Small slide switch | Turning the case on and off |
| 1 | Foldable hard sunglasses case | Houses it all |

Wire the charging case and the pogo pins as in the manuscript's circuit diagrams (Figures 1 and 2). Those don't show the GPS
module or the 220k resistors yet. The case only charges the glasses; the firmware does nothing with it.

There is no distance sensor. Obstacle distances are the AI's estimates from the picture. The glasses only warn by themselves
in walking mode (section 3), which can be late or miss something, so the wearer always needs their cane.

The QR label holds only the code as text: letters, numbers and dashes, 4 to 64 characters. Any QR generator can make it.
The same code goes into the firmware. To use another code later, tap **Change** on the person's profile and scan it.

## Wiring

A suggested layout that has **not been tried on a real board yet**: check it against the XIAO pinout before soldering.

| Part | XIAO pin |
|---|---|
| Battery + and - | BAT pads under the board, + through the switch |
| Battery level: BAT+ - 220k - **pin** - 220k - GND | D0 / GPIO1 |
| Talk button, other side to GND | D1 / GPIO2 |
| Repeat/Emergency button, other side to GND | D10 / GPIO9 |
| LED, through its resistor to GND | D8 / GPIO7 |
| Amplifier BCLK | D3 / GPIO4 |
| Amplifier LRC | D4 / GPIO5 |
| Amplifier DIN | D5 / GPIO6 |
| Amplifier VIN, GND | 3V3 (or battery +, louder), GND |
| GPS RX | D6 / GPIO43 |
| GPS TX | D7 / GPIO44 |
| GPS VCC, GND | 3V3, GND |

- Use the internal pull-ups for the buttons (`INPUT_PULLUP`): pressed reads LOW.
- The microphone is already wired inside: PDM, GPIO 42 (clock) and 41 (data).
- Leave the SD card slot empty; it shares GPIO 7 and 9 with the LED and the button.
- The 5V pin only has power while USB is plugged in, so don't run parts from it.
- Connect every GND together. Check the battery's polarity before plugging it in.

## Set it up on your own laptop

Do this once, to build and test the glasses without the team's laptop. You need Windows, Git and Python 3.13.

1. Get the project and install it:

   ```powershell
   git clone https://github.com/galazel/gabai.git
   cd gabai\AI
   python -m venv .venv
   .venv\Scripts\python -m pip install -r requirements.txt
   ```

2. Create a file named `.env` in the `AI` folder. The first line keeps the data in a simple file, so PostgreSQL isn't needed:

   ```
   DB_CONNECTION=sqlite:///./gabai.db
   JWT_SECRET=type-any-long-random-text-here-at-least-32-characters
   OPEN_ROUTER_KEY=your-own-openrouter-key
   ```

   You can leave out `OPEN_ROUTER_KEY` at first; the microphone, camera, talk button and walking mode steps need it. After adding it, start the server again. Don't commit `.env` or `gabai.db`.

3. Start the server (section 1), then pair a test code at `http://localhost:8000/docs`. No phone is needed:
   1. Run `POST /api/auth/register` and copy the `access_token` it returns. Remember the email and password.
   2. Click **Authorize** and paste it.
   3. Run `POST /api/persons` with any name, relationship and address. Note the `id`.
   4. Run `POST /api/persons/{person_id}/device` with that `id` and the code `GABAI-SAMPLE1`.

Use your own laptop's address and `GABAI-SAMPLE1` in the firmware's `config.h`, and wherever this guide shows another address or code. Your
data stays on your laptop and won't show in the team's app. When the parts are combined, change the server address and the code.

## Put the code on the glasses

The code is in `glasses/gabai_glasses`. It was tested on a laptop with pretend
buttons, microphone and camera against the real server. An earlier version
built without errors for this board. The current version was only built and tested on the laptop. It has **not run on a real board yet**.

1. In `glasses/gabai_glasses`, copy `config.example.h`, name the copy `config.h`, and fill in the Wi-Fi, the laptop's address and
   the glasses code. If the server's `AI/.env` has a `DEVICE_API_KEY` (the team's has), put the same value in `DEVICE_KEY`. Git ignores
   `config.h`, so your password isn't uploaded.
2. Upload it with one of these:
   - **Arduino IDE:** in **File > Preferences > Additional boards manager URLs** paste
     `https://espressif.github.io/arduino-esp32/package_esp32_index.json`. In Boards Manager install **esp32 by Espressif Systems**, version 3.3.x (3.3.12 was used). Open `gabai_glasses.ino`, choose
     the board **XIAO_ESP32S3**, set **Tools > PSRAM > OPI PSRAM**, and press Upload.
   - **PlatformIO:** open the `glasses` folder and press Upload. The first time it downloads a few GB.
3. Open the Serial Monitor at 115200. It should say "Connected to the server". If not, type `i`.

| File | What it has |
|---|---|
| `config.h` | Wi-Fi, server address, glasses code, secret key. `CAMERA_UPSIDE_DOWN` and `KEEP_CAMERA_ON` if the camera needs them |
| `settings.h` | Pins and times |
| `gabai_glasses.ino` | What happens for each button, in walking mode and in an emergency |
| `controls.cpp` | Buttons, light, battery, GPS |
| `camera.cpp`, `sound.cpp` | Camera; microphone and speaker |
| `gabai_api.cpp` | Everything sent to the server and played back |

The wearer can't see a light, so the glasses beep:

| Sound | Meaning |
|---|---|
| One short beep | Speak now |
| A soft tick every few seconds | Still thinking |
| Two beeps going up | Connected to the server |
| Two beeps going down | The server can't be reached, or has a problem |
| Four low beeps, every 30 seconds | The server refuses the glasses: wrong `DEVICE_KEY`, or not paired. **Emergencies can't reach anyone.** During an emergency the glasses keep trying |
| Three beeps | Walking mode can't see: don't rely on it |
| One long beep | Emergency noticed, sending the alert |
| Three quick beeps going up | The alert was sent |
| Three beeps going down | The emergency was stopped and **nobody was alerted** |

If the server refuses an emergency, hold the talk button until you hear three beeps going down to stop it. In every other case it can't
be stopped: the glasses keep trying until the alert is sent.

## 1. Start the server

From the `AI` folder:

```powershell
.venv\Scripts\python -m uvicorn app.main:app --host 0.0.0.0 --port 8000
```

- `--host 0.0.0.0` lets the glasses and the phone reach the laptop. If they can't, allow port 8000
  in Windows Firewall.
- Laptop, phone and glasses must be on the same Wi-Fi or hotspot. The ESP32 only sees **2.4 GHz**.
- Find the laptop's address with `ipconfig`. Put it in the firmware and in `BASE_URL` in
  `MyApplication/app/.env`, then rebuild the app. It can change when you change networks.

Settings in `AI/.env`: `OPEN_ROUTER_KEY` (required), and optionally `AI_MODEL`, `STT_MODEL`, `TTS_MODEL`,
`TTS_VOICE`, `MAX_QUESTIONS_PER_MINUTE` (12), `MAX_QUESTIONS_PER_DAY` (400), `WALK_MODEL` (a faster model for walking mode), `WALK_LOOK_SECONDS` (3), `IDLE_AFTER_SECONDS` (120), `LOCAL_TIMEZONE` (Asia/Manila) and `DEVICE_API_KEY` (if set,
send it from the glasses in an `X-Device-Key` header; without it, anyone on the network who knows the
code can act as the glasses).

## 2. Try it without hardware

Pair a code in the app (any text of 4 or more characters, e.g. `GABAI-7F3K2`), then in the `AI` folder:

```powershell
.venv\Scripts\python simulate_glasses.py --code GABAI-7F3K2
```

Type what the wearer would say. Send a message from the app and it will announce it. `/sos folder` presses the
emergency button and sends the JPEGs in that folder as the live photo. `/walk folder` turns walking mode on and sends the
JPEGs one by one.

## 3. What the firmware must do

The code in `glasses` already does all of this. Read this section to change it, or to write your own.

`CODE` is the code paired in the app. Give the ESP32 HTTP client a timeout of at least 60 seconds.

If the server has a `DEVICE_API_KEY`, every request needs the header `X-Device-Key` with the same value. `401` means that the key is wrong,
and `404` that the code isn't paired: tell the wearer, because an emergency can't get through either.

| When | Request | Then |
|---|---|---|
| Talk button held, then released | `POST /api/ai_conversations/CODE/voice` | Play the WAV |
| Idle | `GET /api/ai_conversations/CODE/announcement` | `204`: nothing. `200`: play the WAV |
| Repeat button pressed | `GET /api/ai_conversations/CODE/repeat` | Play the WAV |
| Repeat button held 3 seconds | `POST /api/devices/CODE/alerts` | Emergency, works without the AI. Keep the `alert_id` from the reply |
| Right after that | `POST /api/devices/CODE/alerts/ALERT_ID/live-photo` | The pictures around the emergency |
| Every 60 seconds | `POST /api/devices/CODE/status` | Set the volume from the reply |
| Walking mode is on | `POST /api/ai_conversations/CODE/look` | `204`: stay quiet. `200`: a warning, play the WAV at once |

**Talk.** When the button goes down, take a JPEG and start recording. When it comes up, send both.
Always send a picture, as `image` or `frames`: that is how "What is this?" works. The body is `multipart/form-data`:

| Field | Content |
|---|---|
| `audio` | WAV or bare samples: 16-bit, mono, 16000 Hz. At most about 2 minutes |
| `image` | JPEG, at most 5 MB. 800x600 or 1024x768 is a good size; use higher for small text |
| `frames` | Optional: up to 20 JPEGs taken while the button was held, oldest first. If the wearer asks for help, they become the emergency's live photo; otherwise they are thrown away |
| `latitude`, `longitude` | Optional, together |
| `battery_level` | Optional, 0-100 |

```
POST /api/ai_conversations/GABAI-7F3K2/voice HTTP/1.1
Host: 192.168.1.7:8000
X-Device-Key: <DEVICE_API_KEY>
Content-Type: multipart/form-data; boundary=gabai
Content-Length: <whole body>

--gabai
Content-Disposition: form-data; name="audio"; filename="a.wav"
Content-Type: audio/wav

<audio bytes>
--gabai
Content-Disposition: form-data; name="image"; filename="p.jpg"
Content-Type: image/jpeg

<jpeg bytes>
--gabai--
```

**Replies.** A 16-bit mono WAV. Read the sample rate from its header (normally 24000 Hz) and give it to the
I2S speaker driver. `X-Volume` (0-100) is how loud to play; the MAX98357A has no volume control, so
multiply the samples. If something goes wrong the WAV says so, and `X-Error` holds the reason.

**Idle.** `/announcement` replies carry `X-Check-Seconds`: how long to wait before asking again (5, or 15
after two quiet minutes, when `X-Idle` is `1`). Keep the microphone and camera off while idle (in walking mode the camera stays on). These
checks never use the AI. Don't ask while recording or playing.

**Walking mode.** The wearer says "start walking mode" and is then warned about holes, steps, vehicles and poles without
asking. It turns itself off after 15 minutes, or when they say "stop walking mode".

1. Every WAV reply, and every `204` from `/announcement` and `/look`, carries `X-Walking` (`1` is on) and `X-Look-Seconds` (3). `status` has the same
   as `walking` and `look_seconds`. Follow the newest one.
2. While it is on, send a new JPEG to `/look` every `X-Look-Seconds`, as `multipart/form-data` with one part named `image`.
   640x480 is enough and faster to send. Send the next picture only after the last one is answered.
3. `200`: stop anything else that is playing and play this at once. `204`: say nothing. It does **not** mean the way is safe.
4. No answer within 10 seconds, or no Wi-Fi: **beep three times**, and again every 30 seconds until it works. The server can't
   tell the wearer when it can't be reached, and silence would sound like "the way is clear".
5. Pause it while the talk button is held, while an answer is playing, and during an emergency. Keep asking `/announcement`.

The camera must point slightly down, so the ground about 1 to 5 metres ahead is in the picture. It uses much more battery.
For testing without the AI key or voice: `POST /api/ai_conversations/CODE/walking` with `{"on": true, "minutes": 5}`.

**Emergency.** Like a Live Photo, the app shows the moments before and after, not only one picture:

1. Repeat button goes **down**: turn the camera on and keep the last 8 JPEGs in PSRAM, one every 200 ms.
   If the button comes up before 3 seconds, throw them away and do the normal repeat.
2. At 3 seconds: send the alert **at once, without pictures**. If it fails, keep trying until the server
   answers `201`. Tell the wearer with a beep.
3. Take 8 more pictures, then send all 16 to `live-photo` as `multipart/form-data`, every part named
   `frames`, oldest first, plus `frame_ms` = `200`. If this fails, try again; the alert is already out.

800x600 at JPEG quality 12 is roughly 30-60 KB a picture, so 16 fit in the 8 MB of PSRAM. If the camera can't keep up
with 5 a second, send the real gap in `frame_ms` (50-1000). A picture cut short is left out by the server.
A few seconds later the AI writes what seems to be happening, any danger, and signs or landmarks that help find
the person. The alert doesn't wait for it.

**Emergency and status** are JSON (`Content-Type: application/json`):

```json
{"title": "Emergency button pressed", "latitude": 10.3236, "longitude": 123.9420}
{"battery_level": 87, "latitude": 10.3236, "longitude": 123.9420}
```

`status` answers `{"volume": 60, "waiting_messages": 0, "walking": false, "look_seconds": 3}`.

## 4. Build one part at a time

Type the letters in the Serial Monitor.

1. **Wi-Fi:** `i` shows the Wi-Fi, PSRAM, battery, GPS and buttons. The app shows the person Online.
2. **Speaker:** `s` says "Hello. The speaker works." (`/speak`). This works even without an AI key, using the laptop's voice.
3. **Microphone:** `m` records for 4 seconds and shows the words the server heard (`/listen`). Needs the AI key.
4. **Camera:** `c` takes a picture, and the glasses describe it (`/voice` with only a picture). Needs the AI key.
5. **Emergency:** hold the repeat button, and check that the alert reaches the phone before the pictures do.
6. **Everything:** hold the talk button and ask "What is this?". Then send a message from the app and wait for the glasses to announce it.
7. **Battery level and GPS**, sent with `status`. Test GPS outdoors: the first position can take a few minutes. The glasses send only
   the position; the server finds the street name. To try a position without the module, run `simulate_glasses.py` and type
   `/at 10.3236 123.9420`.
8. **Walking mode:** indoors first, with a box on the floor. Then turn off the Wi-Fi and check that the glasses beep.

Interactive pages for trying each request: `http://localhost:8000/docs`

Turn on PSRAM ("OPI PSRAM") in the board settings: the recording and pictures don't fit in normal memory.
