# GABAI: overall guide

Start here. This explains the whole system and who does what. The parts list, wiring and exact server requests are in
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
| Laptop server (`AI` folder) | Understands the voice, asks the AI, saves everything in the database |
| Phone app (`MyApplication` folder, Android) | Shows messages, emergencies, battery and location to the guardian |

The laptop is the center: nothing works while it is off. The glasses do no AI work themselves; they only send and receive.

## How the wearer uses it

| To do this | The wearer |
|---|---|
| Ask or say anything | Holds the talk button, speaks, then lets go |
| Hear the last answer again | Taps the repeat button |
| Call for help | Holds the repeat button for 3 seconds |

Example, a message from the guardian:

1. The guardian sends a message in the app.
2. The glasses say who it is from and ask if the wearer wants to hear it.
3. The wearer holds the talk button and says "yes", and the glasses read it.
4. The wearer can then say "tell Mama I'm on my way", and the guardian receives it.

## What the wearer can ask

The AI on the server has 19 tools (in `AI/app/tools.py`) and picks the right one from what the wearer says. The firmware
doesn't call them: it only sends the voice and picture, and plays the answer.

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

What these need from the glasses:

- **Seeing:** a picture sent with every question. The tools can't turn the camera on.
- **Walking mode:** a picture every few seconds while it is on. See [HARDWARE.md](HARDWARE.md#3-what-the-firmware-must-do).
- **Location:** the GPS position. Weather can use the person's home address instead.
- **Battery:** the level sent with the status every 60 seconds.
- **Volume:** play sound at the volume the server sends back.

The glasses can't make phone calls, so `call_guardian` only notifies the guardian. The repeat button and the 3-second
emergency hold don't use the AI.

## What the glasses must do

| When | The glasses |
|---|---|
| Talk button is pressed | Take a picture and start recording |
| Talk button is released | Send the voice and picture, then play the spoken answer |
| Nothing is happening | Ask the server for new messages every 5 seconds, or every 15 when it says it is idle, and play any announcement |
| Repeat button is tapped | Play the last answer again |
| Repeat button is held for 3 seconds | Send the emergency alert at once, beep, then send 16 pictures (8 before, 8 after) |
| Every 60 seconds | Send the battery level and location |
| Walking mode is on | Send a picture every 3 seconds and play any warning at once. Beep if the server can't be reached |

## Part 1: Hardware (glasses)

The ESP32 firmware is not in this repo yet; writing it is part of this work.

1. Follow [Set it up on your own laptop](HARDWARE.md#set-it-up-on-your-own-laptop). You can then build and test without
   the team's laptop or a phone.
2. Get the parts in the [hardware list](HARDWARE.md#hardware-list).
3. Check the [wiring](HARDWARE.md#wiring) against the XIAO pinout before soldering. It is a suggestion that has not been
   tried on a real board. Check the battery's + and - before plugging it in.
4. Write the firmware from [What the firmware must do](HARDWARE.md#3-what-the-firmware-must-do).
5. Build and test one part at a time: Wi-Fi, speaker, microphone, camera, emergency button, everything together, then
   battery level and GPS.

Remember:

- Use **2.4 GHz** Wi-Fi. The ESP32 can't see 5 GHz.
- Turn on **OPI PSRAM** in the board settings, or the pictures and recording won't fit in memory.
- Keep the Wi-Fi name and password, server address and glasses code together at the top of the firmware. They will change.
- There is no distance sensor. The AI estimates distance from the picture. Walking mode can be late or miss something, so the
  wearer always needs their cane.
- The charging case only charges the glasses. It needs no code.

## Part 2: Server and app

1. Put a working OpenRouter key in `AI/.env`.
2. Connect the laptop, phone and glasses to the same 2.4 GHz Wi-Fi or hotspot, with internet.
3. Start the server from the `AI` folder:

   ```powershell
   .venv\Scripts\python -m uvicorn app.main:app --host 0.0.0.0 --port 8000
   ```

4. Find the laptop's address with `ipconfig`. Put it in `BASE_URL` in `MyApplication/app/.env`, then rebuild the app.
5. Install the app on an Android phone from Android Studio, and allow the permissions it asks for.
6. Sign in, add the person, and pair the glasses by scanning or typing their code.

Never commit the `.env` files. They hold passwords and keys.

## Part 3: Put it together

1. In the firmware, change the Wi-Fi details, the server address to the team laptop's, and the glasses code.
2. In the app, open the person's profile, tap **Change**, and enter the glasses code.
3. Check each of these:
   - [ ] The person shows as Online
   - [ ] "What is this?" gets a spoken answer
   - [ ] A message from the app is read aloud, and a spoken reply reaches the app
   - [ ] Holding the repeat button for 3 seconds sends an emergency with a live photo
   - [ ] Battery and location show in the app
   - [ ] Walking mode warns about a box on the floor, and the glasses beep when the Wi-Fi is off

## If something doesn't work

| Problem | Check |
|---|---|
| App or glasses can't connect | The server is on, same Wi-Fi, correct address, port 8000 allowed in Windows Firewall |
| Glasses can't find the Wi-Fi | It must be 2.4 GHz |
| Glasses show offline | They must send their status every 60 seconds |
| "These glasses are not paired yet" | Pair the code first. It must match the one in the firmware |
| The AI doesn't answer | The OpenRouter key and the internet connection |
