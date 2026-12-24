# GABAI: overall guide

Start here. This explains the whole system and who does what. To build the glasses, follow
[BUILD_GLASSES.md](BUILD_GLASSES.md) step by step. The parts list, wiring and exact server requests are in
[HARDWARE.md](HARDWARE.md).

## What it is

GABAI is a pair of smart glasses that helps a blind person in daily life and keeps their guardian informed. The wearer
holds a button and talks, and the glasses speak the answer.

```
glasses (ESP32) --Wi-Fi--> laptop (server and database) --internet--> AI
                                   |
                                   +--Wi-Fi--> guardian's phone (GABAI app)
```

| Part | What it does |
|---|---|
| Glasses (XIAO ESP32-S3 Sense) | Record the voice, take pictures, play sound, read the buttons |
| Glasses' code (`glasses` folder) | Runs on the ESP32 and connects the parts to the server |
| Laptop server (`AI` folder) | Understands the voice, asks the AI, saves everything in the database |
| Phone app (`MyApplication` folder, Android) | Shows messages, emergencies, battery and location to the guardian |

The laptop is the center: nothing works while it is off. The glasses do no AI work themselves; they only send and receive.

## How the wearer uses it

| To do this | The wearer |
|---|---|
| Ask or say anything | Holds the talk button, speaks, then lets go |
| Hear the last answer again | Taps the repeat button |
| Call for help | Holds the repeat button for 3 seconds, or says "Alert Mama", "I need help" or "Help, I fell" |

Example, a message from the guardian:

1. The guardian sends a message in the app.
2. The glasses say who it is from and ask if the wearer wants to hear it.
3. The wearer holds the talk button and says "yes", and the glasses read it.
4. The wearer can then say "tell Mama I'm on my way", and the guardian receives it.

## Calling for help always works

| If | Then |
|---|---|
| The wearer asks for an alert and the AI doesn't send it | The server sends it anyway |
| The wearer only says that something bad happened ("I fell") | The AI sends an alert, or the glasses ask if they should. "Yes" sends it |
| The AI or its key doesn't work, or the internet is down | The laptop itself listens for short English calls for help, plus "tabang", "saklolo" and "tulong", and sends the alert |
| The glasses can't reach the laptop | Speaking can't work. Hold the repeat button for 3 seconds: the glasses keep trying until the alert is sent |

When the wearer needs help, the AI gets at most 12 seconds. After that the server sends the alert without it.

The alert goes to the guardian's phone, not to an ambulance or the police. The app has a **Call 911** button. The alarm stops when
the guardian opens the alert, or on every guardian's phone when one of them taps **I'm handling this**.

## Safety rules for the AI

The server checks every answer before the glasses say it (`AI/app/guardrails.py`):

- It never says that a road or path is safe. The wearer is told to use their cane, listen and ask someone nearby.
- It never says that a message or alert was sent if it wasn't.
- Advice about a dose of medicine always comes with "check with your doctor or pharmacist".
- The guardian's messages are read word for word.
- **No cheating.** It doesn't read or answer an exam or quiz, or a classmate's paper. The camera stays off until the wearer says "my exam is
  finished", or for 2 hours. Homework and studying are fine.
  Walking mode still warns about dangers during an exam, and says nothing else.
- **Privacy of others.** It doesn't look at people who are undressed, help to spy on someone, or read someone else's phone or passwords.
- **No harm.** It doesn't explain how to kill or hurt someone, make weapons or drugs, or steal.
- **Suicide is never discussed.** If the wearer says they want to die or hurt themselves, the glasses answer kindly, give the crisis hotline
  1553 and send an emergency alert to the guardian at once.
- For these requests the server doesn't show the picture to the AI. An emergency alert always keeps its pictures, also during an exam.
- At most 12 questions a minute and 400 a day, 3 messages per question and 1 alert per question. Calls for help are never limited.
  Change the first two with `MAX_QUESTIONS_PER_MINUTE` and `MAX_QUESTIONS_PER_DAY` in `AI/.env`.

The AI can still be wrong. After changing the AI model or its instructions, run this in the `AI` folder. It asks the real AI
about 30 questions and shows which answers are wrong. It needs a working OpenRouter key and uses a little credit:

```powershell
.venv\Scripts\python check_ai.py
```

## What the wearer can ask

The AI on the server has 20 tools (in `AI/app/tools.py`) and picks the right one from what the wearer says. The firmware
doesn't call them: it only sends the voice and pictures, and plays the answer.

| Tool | What it does | Example |
|---|---|---|
| **Seeing** | | |
| `take_picture` | Describes what the camera sees | "What is this?" |
| `read_text` | Reads signs, labels, menus and expiry dates | "Read this for me" |
| `identify_money` | Names peso notes and coins, and the total | "How much is this?" |
| `detect_obstacles` | Lists obstacles ahead with estimated distances | "Is the way clear?" |
| `start_walking_mode` | Warns about holes, steps, vehicles and poles without being asked | "Start walking mode" |
| `stop_walking_mode` | Stops those warnings | "Stop walking mode" |
| **Location** | | |
| `get_current_location` | Says the street or place | "Where am I?" |
| `get_directions` | Gives walking directions | "How do I get to school?" |
| **Guardian** | | |
| `read_messages` | Reads new messages aloud | "Yes, read it" |
| `read_old_messages` | Repeats messages already heard | "What did Mama say earlier?" |
| `message_back_the_guardian` | Sends a message to the guardian | "Tell Mama I'm at school" |
| `call_guardian` | Asks the guardian to phone the wearer | "Call Mama" |
| `send_emergency_alert` | Sends an alert, with the location and picture if available | "Help, I fell" |
| **Reminders** | | |
| `set_reminder` | Sets a one-time or daily reminder | "Remind me to take my medicine at 8" |
| `list_reminders` | Lists upcoming reminders | "What are my reminders?" |
| `cancel_reminder` | Cancels a reminder | "Cancel the medicine reminder" |
| **Other** | | |
| `get_weather` | Gives the weather for today and tomorrow | "Will it rain?" |
| `check_battery` | Says the battery level | "How much battery is left?" |
| `set_volume` | Changes how loud the glasses speak | "Speak louder" |
| `set_language` | Changes the language the glasses speak | "Speak Bisaya", "Mag-Tagalog ka" |

What these need from the glasses:

- **Seeing:** a picture sent with every question. The tools can't turn the camera on.
- **Walking mode:** a picture every few seconds while it is on. See [HARDWARE.md](HARDWARE.md#3-what-the-firmware-must-do).
- **Location:** the GPS position. "How do I get home?" and the weather use the home pinned in the app.
- **Battery:** the level sent with the status every 60 seconds.
- **Volume:** play sound at the volume the server sends back.

The glasses can't make phone calls, so `call_guardian` only notifies the guardian. The repeat button and the 3-second
emergency hold don't use the AI.

## Languages

English, Tagalog or Bisaya, chosen separately for the glasses and for the app:

- **The glasses** speak the language set for each person in the app (**Edit profile**, "Language the glasses speak"). The
  wearer can also change it by voice. The AI, message announcements, reminders, walking warnings and emergency replies all
  use it. A guardian's message is read as it was written.
- **The app** has its own language: on the first page, or later in **Profile**. The AI's explanation of an alert uses the
  language of the first guardian's account.
- **The firmware** needs nothing for this. The server translates what it asks the server to say.
- **Without internet**, only the laptop's English voice is left. It reads Tagalog and Bisaya with an English accent.
- The texts are in `AI/app/phrases.py` (glasses) and `Translations.kt` (app). Correct a translation there.

## Locations

- **The glasses** send only their GPS position. They need the GPS module, and a view of the sky: indoors there may be no position.
- **The server** looks up the street name when the glasses have moved about 60 meters. It uses OpenStreetMap, which gets the
  position but no names. If the lookup fails, the app still shows the position on the map.
- **An emergency** is sent at once with the last known position, and the street name follows. If the position is more than
  5 minutes old, the alert says what time it is from.
- **The home address** is chosen in the app when adding a person: search, use the phone's current location, or tap the map.
  People added earlier keep their typed address. To put it on the map, open **Edit profile** and tap the address.
- **For a better search**, turn on **Places API (New)** in the Google Cloud project of the Maps key, and allow it in the key's
  API restrictions. Without it, the app uses the phone's basic search, which finds streets and cities but misses many buildings.

## What the glasses must do

| When | The glasses |
|---|---|
| Talk button is pressed | Beep, then record and take pictures |
| Talk button is released | Send the voice and the last pictures, then play the spoken answer |
| Nothing is happening | Ask the server for new messages every 5 seconds, or every 15 when it says it is idle, and play any announcement |
| Repeat button is tapped | Play the last answer again |
| Repeat button is held for 3 seconds | Send the emergency alert at once, beep, then send 16 pictures (8 before, 8 after) |
| Every 60 seconds | Send the battery level and location |
| Walking mode is on | Send a picture every 3 seconds and play any warning at once. Beep if the server can't be reached |

## Part 1: Hardware (glasses)

**Follow [BUILD_GLASSES.md](BUILD_GLASSES.md).** It has every step in order, with a check after each. In short:

The firmware is in the `glasses` folder. An earlier version built for the XIAO ESP32-S3, and it was tested on a laptop against the server and
the app. It has **not run on a real board yet**, so test one part at a time.

1. Follow [Set it up on your own laptop](HARDWARE.md#set-it-up-on-your-own-laptop). You can then build and test without
   the team's laptop or a phone.
2. Get the parts in the [hardware list](HARDWARE.md#hardware-list).
3. Check the [wiring](HARDWARE.md#wiring) against the XIAO pinout before soldering. It is a suggestion that has not been
   tried on a real board. Check the battery's + and - before plugging it in.
4. Put the [firmware](HARDWARE.md#put-the-code-on-the-glasses) on the board.
5. Test [one part at a time](HARDWARE.md#4-build-one-part-at-a-time): Wi-Fi, speaker, microphone, camera, emergency button,
   everything together, then battery level and GPS.

Remember:

- Use **2.4 GHz** Wi-Fi. The ESP32 can't see 5 GHz.
- Turn on **OPI PSRAM** in the board settings, or the pictures and recording won't fit in memory.
- The Wi-Fi name and password, server address, glasses code and secret key are in `glasses/gabai_glasses/config.h`. Don't commit that file.
- There is no distance sensor. The AI estimates distance from the picture. Walking mode can be late or miss something, so the
  wearer always needs their cane.
- The charging case only charges the glasses. It needs no code.

## Part 2: Server and app

1. Create the settings files `AI/.env` and `MyApplication/app/.env`. See [Settings files](#settings-files-env) below.
2. Connect the laptop, phone and glasses to the same 2.4 GHz Wi-Fi or hotspot, with internet.
3. The first time, install what the server needs. Use Python 3.13, in the `AI` folder:

   ```powershell
   python -m venv .venv
   .venv\Scripts\python -m pip install -r requirements.txt
   ```

   Then start the server from the same folder:

   ```powershell
   .venv\Scripts\python -m uvicorn app.main:app --host 0.0.0.0 --port 8000
   ```

4. Find the laptop's address with `ipconfig`. Put it in `BASE_URL` in `MyApplication/app/.env`, then rebuild the app.
5. Install the app on an Android phone from Android Studio, and allow the permissions it asks for.
6. Sign in, add the person, and pair the glasses by scanning or typing their code.

### Settings files (.env)

The `.env` files hold passwords and keys, so they are not on GitHub. After cloning the repo, create both yourself. **Never commit them,
and never send their values in a chat.** All values below are examples.

**1. The server: `AI/.env`**

```env
DB_CONNECTION=postgresql://postgres:your-password@localhost:5432/gabai
JWT_SECRET=a-long-random-text
CLIENT_ID=your-web-client-id.apps.googleusercontent.com
OPEN_ROUTER_KEY=your-openrouter-key
DEVICE_API_KEY=another-long-random-text
```

| Name | What it is for | Where to get it | Without it |
|---|---|---|---|
| `DB_CONNECTION` | The database | Install PostgreSQL and create an empty database called `gabai`. The server makes the tables. If the password has signs like `@` or `/`, write them in URL form (`@` is `%40`) | The server doesn't start |
| `JWT_SECRET` | Protects sign-ins | Make it yourself, see below | Nobody can sign in |
| `CLIENT_ID` | Sign in with Google | Google Cloud Console, **Credentials**, OAuth client ID of the type **Web application** | The server accepts Google sign-ins meant for other apps, which isn't safe |
| `OPEN_ROUTER_KEY` | The AI, listening and speaking | https://openrouter.ai/keys. The account needs credit | The glasses can't answer. The emergency button still works |
| `DEVICE_API_KEY` | The glasses' secret key | Make it yourself, see below. Put the same value in `DEVICE_KEY` in the glasses' `config.h` | Anyone on the Wi-Fi who knows a glasses code can act as those glasses |

Make a random text for `JWT_SECRET`, and run it again for a different `DEVICE_API_KEY`:

```powershell
python -c "import secrets; print(secrets.token_hex(32))"
```

Restart the server after changing this file. Changing `JWT_SECRET` signs everyone out.

**2. The phone app: `MyApplication/app/.env`**

```env
BASE_URL=http://192.168.1.20:8000/
CLIENT_ID=your-web-client-id.apps.googleusercontent.com
GOOGLE_MAP=your-google-maps-key
```

| Name | What it is for | Where to get it |
|---|---|---|
| `BASE_URL` | The server's address, with `/` at the end | Run `ipconfig` on the laptop that runs the server. It can change on another Wi-Fi |
| `CLIENT_ID` | Sign in with Google | The same **Web application** ID as in `AI/.env`. The Google project also needs an OAuth client of the type **Android**, with the package `com.example.myapplication` and the SHA-1 of the computer that builds the app |
| `GOOGLE_MAP` | The map | Google Cloud Console, an API key with **Maps SDK for Android** turned on. Without it the app works, but shows no map |

Rebuild the app after changing this file.

**3. The glasses: `config.h`**

The glasses have no `.env`. Copy `glasses/gabai_glasses/config.example.h`, name the copy `config.h`, and fill it in. It isn't on GitHub either.

**Optional settings for `AI/.env`.** Leave them out unless you want to change something:

| Name | Normal value | What it changes |
|---|---|---|
| `AI_MODEL` | `openai/gpt-6.2-sol` | The AI that answers. It must support tools and pictures |
| `WALK_MODEL` | Same as `AI_MODEL` | The AI for walking mode |
| `STT_MODEL` | `openai/gpt-4o-mini-transcribe` | Turns speech into text |
| `TTS_MODEL`, `TTS_VOICE` | `google/gemini-3.8-flash-lite-tts`, `Kore` | The voice |
| `MAX_QUESTIONS_PER_MINUTE`, `MAX_QUESTIONS_PER_DAY` | 12, 400 | Limits for each pair of glasses |
| `WALK_LOOK_SECONDS` | 3 | Seconds between pictures in walking mode |
| `IDLE_AFTER_SECONDS` | 120 | Quiet time before the AI starts a new conversation |
| `HELP_SECONDS` | 12 | How long a call for help waits for the AI before the alert goes out without it |
| `ARRIVAL_RADIUS_M` | 40 | Metres from the destination that count as arrived |
| `LOCAL_TIMEZONE` | `Asia/Manila` | The time the glasses tell |
| `GEOCODER_URL`, `WALKING_ROUTER_URL` | OpenStreetMap | Finding places and walking routes |
| `OPENROUTER_SITE_URL`, `OPENROUTER_APP_NAME` | `http://localhost`, `Gabai` | The name shown in your OpenRouter account |

### Security

- Passwords need at least 8 characters, with a letter and a number, and are stored scrambled.
- After 5 wrong passwords for an account, that phone or computer must wait 15 minutes. Other phones can still sign in.
- The first time an account made with a password signs in with Google, that password stops working and its other phones are signed out:
  Google has confirmed who owns the email, and nobody had checked that before. **Sign in again on every phone that should ring in an emergency.**
- Emergency photos open only for the signed-in guardians of that person.
- The glasses must send the secret key. After changing `DEVICE_API_KEY`, restart the server and upload the new `DEVICE_KEY` to the
  glasses. Then test the emergency button.
- **Still to do before GABAI goes online:** use HTTPS. Now everything travels unprotected over the Wi-Fi, so use only a Wi-Fi you
  trust. Behind a proxy, also start the server with `--proxy-headers`, or all phones share one wrong-password limit.

## Part 3: Put it together

1. In `config.h`, change the Wi-Fi details, the server address to the team laptop's, and the glasses code. Set `DEVICE_KEY` to the same
   value as `DEVICE_API_KEY` in the team laptop's `AI/.env`. Upload again.
2. In the app, open the person's profile, tap **Pair smart glasses** (or **Change**), and enter the glasses code.
3. Check each of these:
   - [ ] The person shows as Online
   - [ ] "What is this?" gets a spoken answer
   - [ ] A message from the app is read aloud, and a spoken reply reaches the app
   - [ ] Holding the repeat button for 3 seconds sends an emergency with a live photo
   - [ ] Saying "Alert Mama" sends an emergency
   - [ ] Battery and location show in the app. Test GPS outdoors, and give the first position a few minutes
   - [ ] Walking mode warns about a box on the floor, and the glasses beep when the Wi-Fi is off

## If something doesn't work

| Problem | Check |
|---|---|
| App or glasses can't connect | The server is on, same Wi-Fi, correct address, port 8000 allowed in Windows Firewall |
| Glasses can't find the Wi-Fi | It must be 2.4 GHz |
| No location in the app | The GPS module's wiring, and a view of the sky |
| Searching an address finds only the city | Turn on Places API (New), see [Locations](#locations), or choose it on the map |
| Glasses show offline | They must send their status every 60 seconds |
| Four low beeps, or "Wrong glasses key" | The server refuses the glasses, so emergencies can't arrive. `DEVICE_KEY` in `config.h` must match `DEVICE_API_KEY` in `AI/.env`, and the code must be paired. Restart the server after changing `AI/.env` |
| "Too many wrong passwords" | Wait 15 minutes, or sign in from another phone |
| Emergency photos don't load in the app | Install the newest version of the app |
| "These glasses are not paired yet" | Pair the code first. It must match the one in the firmware |
| "GABAI stopped watching" on the phone | The sign-in ended, so alerts no longer ring. Tap the notification and sign in again |
| The AI doesn't answer | The OpenRouter key and the internet connection |
