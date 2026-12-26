# GABAI glasses: the complete hardware manual

Everything the hardware person needs is in this one file: what the system is, how it works, the parts, the wiring, how to connect
everything, how to test it, and what to do when something fails.

> **Read this first**
> - The glasses' code was tested on a laptop with pretend buttons, microphone and camera. It has **never run on a real board**, and the
>   wiring hasn't been tried either. Only an earlier version was built for this board, so the first upload can even show a code error: send the
>   full error text to the team. Expect small fixes, and check each part before you go on.
> - A lithium battery can catch fire if it is shorted or connected the wrong way round. Follow [step 8](#step-8-battery) exactly.
> - GABAI is a helper, not a safety device. The wearer always needs their cane.

**Contents**

| Part | What is in it |
|---|---|
| [1. What GABAI is](#1-what-gabai-is) | The whole system in one minute |
| [2. How the wearer uses it](#2-how-the-wearer-uses-it) | Buttons, sounds and the light |
| [3. How it works inside](#3-how-it-works-inside) | What happens after each button press |
| [4. Hardware list](#4-hardware-list) | Parts and tools to buy |
| [5. Wiring](#5-wiring) | Which pin goes where, and power |
| [6. Build it step by step](#6-build-it-step-by-step) | 11 steps with a check after each |
| [7. Settings and running the whole system](#7-settings-and-running-the-whole-system) | All required settings, and how to run the server, glasses, app and simulator |
| [8. Final test](#8-final-test) | Before anyone wears the glasses |
| [9. Using and charging it](#9-using-and-charging-it) | For every day |
| [10. If something doesn't work](#10-if-something-doesnt-work) | Problems and fixes |
| [11. Technical details](#11-technical-details) | Settings, code files and server requests |
| [12. Words explained](#12-words-explained) | GPIO, PSRAM, I2S and others |

In a hurry to build? Read parts 1 to 5, then do part 6 in order. Part 7 has every
setting and how to start each program. Part 11 is only for changing the code.

## 1. What GABAI is

GABAI is a pair of smart glasses that helps a blind person in daily life and keeps their guardian informed. The wearer holds a button
and talks. The glasses record the voice, take a picture and speak the answer.

The wearer can ask what is in front of them, have signs and money read out, hear and answer the guardian's messages, ask for directions
and the weather, set reminders, be warned about holes and steps while walking, and call for help.

```
                 Wi-Fi                          internet
  GLASSES  <--------------->  LAPTOP (server)  <--------->  AI service (OpenRouter)
  (ESP32)                     port 8000
                                  ^
                                  | Wi-Fi
                                  v
                              GUARDIAN'S PHONE (GABAI app)
```

| Part | Its job | Folder in the repo |
|---|---|---|
| **Glasses** | Record the voice, take pictures, play sound, read the buttons, battery and GPS. **This is your part** | `glasses` |
| **Laptop server** | The center. Turns speech into text, asks the AI, speaks the answer, saves everything in a database | `AI` |
| **Phone app** | Shows the guardian messages, emergencies, battery and location | `MyApplication` |

Good to know:

- **The glasses don't think.** They only send and receive. All AI work happens through the laptop.
- **Nothing works while the laptop is off**, asleep or on another Wi-Fi.
- **The glasses never talk to the phone directly.** Everything goes through the laptop.
- **There is no Bluetooth, no SIM card and no distance sensor.** Distances are the AI's guess from the picture.

## 2. How the wearer uses it

### Buttons

| Button | Action | What happens |
|---|---|---|
| **Talk** | Hold, wait for the beep, speak, let go | The glasses answer. One recording is at most 1 minute |
| **Repeat** | Tap | Says the last answer again |
| **Repeat** | Hold for 3 seconds | **Emergency:** alerts the guardian |
| **Talk** | Press while the glasses are speaking | Stops the voice and starts a new recording |
| **Repeat** | Tap while the glasses are speaking | Starts the last answer again |

No button stops the sentence "I alerted your guardian" after an emergency.

The wearer can also ask for help by voice: "Alert Mama", "I need help" or "Help, I fell".

### Sounds

The wearer can't see a light, so the glasses beep:

| Sound | Meaning |
|---|---|
| One short beep | Speak now |
| A soft tick every few seconds | Still thinking |
| Two beeps going up | Connected to the server |
| Two beeps going down | The server can't be reached, or has a problem |
| Four low beeps, every 30 seconds | The server refuses the glasses: wrong secret key, or not paired. **Emergencies can't reach anyone** |
| Three beeps on the same tone | Walking mode can't see: don't rely on it |
| One long beep | Emergency noticed, sending the alert |
| Three quick beeps going up | The alert was sent |
| Three beeps going down | The emergency was stopped and **nobody was alerted** |

### Light

| Light | Meaning |
|---|---|
| Your LED blinks | Looking for the Wi-Fi |
| Your LED stays on | Connected to the Wi-Fi. This doesn't mean that the server answers: listen for the beeps |
| Small red light on the board | Charging. It blinks while charging and goes off when full |

### Languages

The glasses speak English, Tagalog or Bisaya. The guardian chooses it in the app, or the wearer says "Speak Bisaya". The hardware needs
nothing for this.

## 3. How it works inside

### When the wearer asks something

1. The talk button goes down. The glasses beep, start recording and turn the camera on.
2. While the button is held they take a picture about every 0.2 seconds and keep the newest 8.
3. The button comes up. The glasses send the voice, the pictures, the GPS position and the battery level to the laptop.
4. The laptop turns the voice into text. The AI gets the text and the sharpest picture, and picks what to do.
5. The laptop turns the answer into sound and sends it back. The glasses play it while it arrives.

If no answer comes within 60 seconds, the glasses beep.

### When the guardian sends a message

1. The guardian writes it in the app, and the laptop saves it.
2. The glasses ask the laptop "anything new?" every 5 seconds, or every 15 seconds after two quiet minutes. This costs no AI credit.
3. The laptop answers with sound: who the message is from, and whether the wearer wants to hear it.
4. The wearer holds the talk button and says "yes". The glasses read it, and the wearer can answer the same way.

Reminders arrive the same way.

### When there is an emergency

1. The repeat button goes down. If it is held longer than a tap, the camera starts taking pictures.
2. After 3 seconds the glasses beep and send the alert **at once, before the pictures**, so nothing delays it.
3. The phone rings and shows the last known place on a map.
4. The glasses take more pictures and send up to 16, from before and after the moment. The app shows them as a moving photo.
5. A little later the AI adds what seems to be happening.

If the laptop can't be reached, the glasses **keep trying every few seconds until it works**. The emergency button doesn't need the AI, so it also
works without internet, as long as the glasses, laptop and phone share the same Wi-Fi.

The alert goes to the guardian's phone, **not** to an ambulance or the police.

### In walking mode

The wearer says "Start walking mode". The glasses then send a picture about every 3 seconds, and the AI answers only if it sees a danger such as a hole,
step, vehicle or pole. It stops after 15 minutes, or with "Stop walking mode". It can be late or miss something.

### All the time

- Every 60 seconds the glasses send the battery level and position. If the laptop hears nothing for 5 minutes, the app shows them as offline.
- If the Wi-Fi is lost, the glasses try again every 10 seconds by themselves.
- The camera and microphone are off when nobody uses them.

### What still works when something is missing

| Missing | Questions | Messages | Emergency button |
|---|---|---|---|
| Internet, or the AI key doesn't work | No. The laptop still hears short English calls for help, plus "tabang", "saklolo" and "tulong" | Only announced, in the laptop's English voice. They can't be read or answered until the AI works again. Then say "Read my messages" | **Yes** |
| GPS | Yes, but no directions from where they are | Yes | **Yes**, with the last known place |
| Laptop or Wi-Fi | No | No | Not yet: it keeps trying until the connection is back |
| Battery | No | No | No |

### What the AI refuses

This is on purpose and **not a hardware fault**:

- **Exams.** After someone says "I'm taking an exam", or asks for an exam's answers, the glasses won't answer questions about what the camera sees until they say "My exam is finished", or for 2
  hours. The camera still works: the laptop just doesn't use the pictures. Walking mode still warns about dangers.
- **Privacy.** Undressed people, secret pictures, and other people's phones and passwords.
- **Harm.** How to hurt someone, weapons, drugs and stealing.
- **Suicide.** The glasses don't talk about it. If the wearer says they want to die or hurt themselves, the glasses answer kindly, give the crisis hotline 1553 and
  **alert the guardian at once**. Don't try this on the team's system without telling the guardian first.

Emergencies always work, also during an exam.

## 4. Hardware list

### For the glasses

| Qty | Part | For | Needed |
|---|---|---|---|
| 1 | Seeed XIAO ESP32-S3 **Sense**, with its Wi-Fi antenna | Main board. The camera, microphone and memory (PSRAM) are included. The version without "Sense" has no camera | Yes |
| 1 | MAX98357A I2S amplifier | Drives the speaker | Yes |
| 1 | Small speaker, **8 ohm**, 1-3 W | Spoken answers. A 4 ohm one can take too much power | Yes |
| 2 | Push buttons (momentary) | Talk, and Repeat/Emergency | Yes |
| 1 | 3.7 V LiPo battery **with a protection circuit**, 500 mAh or more, as big as the frame can carry | Power | Yes |
| 1 | Small slide switch | Turns the glasses off. It must be on to charge | Yes |
| 2 | 220k resistors | Measuring the battery | For the battery level |
| 1 | GPS module with serial (UART) output that works on 3.3 V, e.g. NEO-6M | Location, map, trips, directions | For anything with location |
| 1 | LED | Shows the Wi-Fi | Yes |
| 1 | Resistor, 220 to 1000 ohm | For the LED | Yes |
| 1 | Printed QR label with the glasses code | Pairing with the app. The code can also be typed | Yes |
| 1 pair | Plug and socket that fit the battery's plug, often JST-PH 2.0 | Taking the battery out safely | Yes |
| 1 set | Thin wires, connectors, heat-shrink | Connecting it | Yes |
| 1 | Heat sink for the board. It usually comes with the Sense | Cooling | Yes |
| 1 | 3D-printed eyeglasses frame | Holds everything | Yes |

### For the charging case

| Qty | Part | For |
|---|---|---|
| 2 | Pogo pin charging modules | Contacts between the case and the glasses |
| 5 | 1N5817 Schottky diodes | Stop USB and pogo-pin power from feeding back into each other |
| 1 | Protected 18650 Li-ion battery with holder | Stores energy in the case |
| 1 | IP5306 power bank charging module | Charges the case battery and gives 5 V to the pogo pins |
| 1 | 6 V solar panel | Backup charging |
| 1 | 5 V 2 A solar regulator | Steady 5 V from the panel |
| 1 | Small slide switch | Turns the case on and off |
| 1 | Foldable hard sunglasses case | Holds it all |

### Tools

- A laptop with Windows, and a **USB-C data cable**. Many cheap cables only charge, and then the board doesn't show up.
- Soldering iron and solder, breadboard, jumper wires, pin headers
- Multimeter. Don't connect a battery without one.

### The QR label

It holds only the code as text: letters, numbers and dashes, 4 to 64 characters, for example `GABAI-7F3K2`. Any QR generator can make it. **The same code goes into the
glasses' `config.h`.** Give every pair of glasses its own code.

## 5. Wiring

### The board

Seen from the front, with the USB port at the top. **Compare it with the names printed on your board before you solder.**

```
                      +---[ USB-C ]---+
   Battery level  D0  |               |  5V    only for the case (step 11)
   Talk button    D1  |               |  GND   all grounds
   (free)         D2  |     XIAO      |  3V3   amplifier, GPS
   Speaker BCLK   D3  |   ESP32-S3    |  D10   Repeat/Emergency button
   Speaker LRC    D4  |     Sense     |  D9    (free)
   Speaker DIN    D5  |               |  D8    LED
   GPS RX         D6  |               |  D7    GPS TX
                      +---------------+
              Under the board: BAT- (closer to USB) and BAT+
```

### All connections

| From | To | Pin number in the code |
|---|---|---|
| Talk button, one side | D1 | GPIO 2 |
| Talk button, other side | GND | |
| Repeat/Emergency button, one side | D10 | GPIO 9 |
| Repeat/Emergency button, other side | GND | |
| Amplifier BCLK | D3 | GPIO 4 |
| Amplifier LRC | D4 | GPIO 5 |
| Amplifier DIN | D5 | GPIO 6 |
| Amplifier VIN | 3V3 | |
| Amplifier GND | GND | |
| Amplifier + and - outputs | The two speaker wires | |
| GPS TX | D7 | GPIO 44 |
| GPS RX | D6 | GPIO 43 |
| GPS VCC | 3V3 | |
| GPS GND | GND | |
| LED, long leg, through its resistor | D8 | GPIO 7 |
| LED, short leg | GND | |
| Battery + | The switch, then BAT+ | |
| Battery - | BAT- | |
| BAT+, through a 220k resistor | D0 | GPIO 1 |
| D0, through the other 220k resistor | GND | |
| Charging case, pogo pin +, through a 1N5817 diode (its stripe towards the board) | 5V | |
| Charging case, pogo pin - | GND | |

Already connected inside the board: the camera, and the microphone (PDM: GPIO 42 is the clock, 41 the data).

### Rules

- **Unplug USB and the battery before you change or solder any wire.**
- Connect every GND together.
- **Never connect a speaker wire to GND.** Both go only to the amplifier.
- **Never connect the battery directly to D0**, only through the resistors. It would damage the board.
- **Never connect the case's 5 V to BAT+, the battery or 3V3.** The battery can catch fire, or the board breaks.
- **Never let BAT+ and 3V3 touch.** That breaks the board and the GPS.
- Leave the SD card slot empty. It uses the same pins as the LED and the repeat button.
- The buttons need no resistors. The board has them inside.
- Attach the Wi-Fi antenna. Without it the connection is weak.

### Power

| Fact | What it means for you |
|---|---|
| The battery feeds the board, and the board's **3V3** pin feeds the amplifier and GPS | 3V3 can give at most 700 mA for everything. That is why the speaker must be 8 ohm |
| The **5V** pin has power only while USB is plugged in | Don't run parts from it. It is also where 5 V from the case comes in |
| The board charges the battery over USB-C, slowly: about 50 to 100 mA, depending on the version | A 500 mAh battery needs roughly 5 to 10 hours or more |
| Walking mode uses the camera and Wi-Fi all the time | The battery empties much faster. Measure how long yours lasts |

The slow charging also means that a bigger battery takes longer to fill. If you need faster charging, talk to the team first: it takes a separate charging module.

## 6. Build it step by step

Do the steps in order, and go on only when a step's **check** works. That way, when something fails, you know which part it is.

| Step | What you add | You need |
|---|---|---|
| [1](#step-1-prepare-the-laptop) | The server on your own laptop | Laptop |
| [2](#step-2-put-the-code-on-the-board) | The code on the bare board | XIAO ESP32-S3 Sense, antenna, USB-C data cable |
| [3](#step-3-microphone-and-camera) | Microphone and camera test | Nothing more, they are on the board |
| [4](#step-4-speaker) | Speaker | Amplifier, speaker, breadboard, jumper wires, pin headers, soldering iron |
| [5](#step-5-buttons) | Two buttons | 2 push buttons |
| [6](#step-6-light) | Light | LED and its resistor |
| [7](#step-7-gps) | GPS | GPS module |
| [8](#step-8-battery) | Battery and switch | Protected LiPo, slide switch, two 220k resistors, multimeter |
| [9](#step-9-walking-mode) | Walking mode test | A box to put on the floor |
| [10](#step-10-join-the-teams-system) | The team's server and app | Team laptop and phone |
| [11](#step-11-put-it-in-the-frame) | The frame and charging case | 3D-printed frame, case parts |

Before step 4, solder pin headers to the XIAO and the modules if they have none, and one wire to each of the two **BAT** pads under the
XIAO. Cover the free ends with tape. You can't reach those pads later. Then use a breadboard for steps 4 to 8, and solder the rest in step 11.

### Step 1: Prepare the laptop

The glasses do nothing alone, so first run the server on your own laptop. You then don't need the team's laptop or a phone until step 10. You need
Windows, [Git](https://git-scm.com/downloads) and [Python](https://www.python.org/downloads/). Choose a Python **3.13** version, not the newest one. After installing both, close PowerShell and
open it again.

**Install it (once):**

1. Open PowerShell and get the project:

   ```powershell
   git clone https://github.com/galazel/gabai.git
   cd gabai\AI
   py -3.13 -m venv .venv
   .venv\Scripts\python -m pip install -r requirements.txt
   ```

2. In the same window, make the settings file `.env`. This also makes a random secret, and keeps the data in a simple file, so you don't need PostgreSQL:

   ```powershell
   $secret = .venv\Scripts\python -c "import secrets; print(secrets.token_hex(32))"
   Set-Content .env "DB_CONNECTION=sqlite:///./gabai.db"
   Add-Content .env "JWT_SECRET=$secret"
   Add-Content .env "OPEN_ROUTER_KEY="
   ```

3. The AI key can wait until step 5. When you have one, open the file with `notepad .env`, put the key right after `OPEN_ROUTER_KEY=`, save, and restart the server. Get it at
   [openrouter.ai/keys](https://openrouter.ai/keys), or ask the team. The account needs credit.

Never put `.env` or `gabai.db` on GitHub. [Part 7](#7-settings-and-running-the-whole-system) explains every setting.

**Start the server (every time), from the `AI` folder:**

```powershell
.venv\Scripts\python -m uvicorn app.main:app --host 0.0.0.0 --port 8000
```

Leave that window open, and don't let the laptop sleep. Ctrl+C stops the server.

**Pair a test code (once).** Open `http://localhost:8000/docs` on the laptop. For each request, click it, then **Try it out**, fill it in, and click **Execute**:

1. `POST /api/auth/register`. Replace the text in the box with this, with your own email and password. The password needs at least 8 characters, with a letter and a number, and no spaces.
   Copy the `access_token` from the answer, without the quotes. Remember the email and password.

   ```json
   {"name": "Test Builder", "email": "me@example.com", "password": "solder123"}
   ```

2. Click **Authorize** at the top, paste the token, and click **Authorize** again.
3. `POST /api/persons`. Note the `id` in the answer, normally `1`.

   ```json
   {"full_name": "Ana", "relationship": "Daughter", "address": "Mandaue City"}
   ```

4. `POST /api/persons/{person_id}/device`. Type that `id` in the `person_id` field.

   ```json
   {"device_code": "GABAI-SAMPLE1"}
   ```

`200` or `201` means that it worked. `422` means that something in the box is wrong: the answer says what.

**Connect it to the Wi-Fi:**

1. Connect the laptop to a **2.4 GHz** Wi-Fi or phone hotspot. The board can't see 5 GHz.
2. Run `ipconfig` and write down the **IPv4 Address** of the Wi-Fi, for example `192.168.1.50`. This is the server address.
3. If Windows asks whether Python may use the network, allow it.

**Check:** on a phone on the same Wi-Fi, open `http://192.168.1.50:8000/docs`, with your own address. A page titled "GABAI API" opens.

If it doesn't open, the glasses can't connect either. Open PowerShell **as administrator** and allow port 8000:

```powershell
New-NetFirewallRule -DisplayName "GABAI server" -Direction Inbound -Protocol TCP -LocalPort 8000 -Action Allow -Profile Private
```

Also set this Wi-Fi to **Private network** in the Windows network settings. Some school and public Wi-Fi networks don't let devices see each other: use a phone hotspot then.

### Step 2: Put the code on the board

Use only the board for now, powered by USB. No battery yet.

1. Attach the Wi-Fi antenna. Check that the camera board is clicked onto the main board, and that the SD card slot is empty.
   Stick the heat sink onto the metal pad under the board, without covering the two BAT pads.
2. In `glasses/gabai_glasses`, copy `config.example.h` and name the copy `config.h`. In File Explorer first turn on **View > File name extensions** (Windows 11: **View > Show**), or it
   easily becomes `config.h.h` or `config.h.txt`. Open it with Notepad and fill in:

   | Line | Value |
   |---|---|
   | `WIFI_NAME`, `WIFI_PASSWORD` | The 2.4 GHz Wi-Fi. Capital letters matter |
   | `SERVER_ADDRESS` | The laptop's address from step 1 |
   | `SERVER_PORT` | `8000` |
   | `GLASSES_CODE` | `GABAI-SAMPLE1` |
   | `DEVICE_KEY` | Leave it empty on your own laptop. The team's system needs it in step 10 |
   | `CAMERA_UPSIDE_DOWN` | `true` only if the pictures are upside down |
   | `KEEP_CAMERA_ON` | `true` only if the camera works once and then fails. It empties the battery faster |

   Never put `config.h` on GitHub. It has your Wi-Fi password. Git already ignores it.
3. Install the [Arduino IDE](https://www.arduino.cc/en/software). In **File > Preferences > Additional boards manager URLs**, paste:

   ```
   https://espressif.github.io/arduino-esp32/package_esp32_index.json
   ```

4. In **Tools > Board > Boards Manager**, search `esp32` and install **esp32 by Espressif Systems**, version 3.3.x (3.3.12 was used). It is a big
   download. No other libraries are needed.
5. Open `glasses/gabai_glasses/gabai_glasses.ino`. In the **Tools** menu choose:

   | Setting | Value |
   |---|---|
   | Board | **XIAO_ESP32S3** |
   | PSRAM | **OPI PSRAM** |
   | Port | The one that appears when you plug the board in |

6. Press **Upload**. If the upload fails, unplug the board, hold its **B** (BOOT) button while you plug it in, let go, and upload again.
   After an upload done this way, press the **R** (reset) button once, or the code won't start.
7. Open the **Serial Monitor**, set it to **115200**, type `i` and press Enter.

If you prefer PlatformIO, open the `glasses` folder and press Upload. The first time it downloads a few GB.

**Check:** you see lines like these. The battery number means nothing yet.

```
Wi-Fi: connected, address 192.168.1.23, signal -52
PSRAM: 6300000 bytes free
Battery: ...
GPS: no position yet (try outdoors) 0.000000, 0.000000
Buttons: talk up, repeat up
```

Then type `s`. It must show `Speaker: 200`, even without a speaker. That means the server answers.

| If you see | Do this |
|---|---|
| `Wi-Fi: NOT connected` | Check the name and password. It must be 2.4 GHz |
| `PSRAM: 0 bytes free` | Set **OPI PSRAM** and upload again |
| `Speaker: -1`, or `The server can't be reached` | Check `SERVER_ADDRESS`, the server and the firewall (step 1) |
| `404 ... These glasses are not paired yet`, and four low beeps | The code in `config.h` must be the same as the one you paired |
| `401 ... Wrong glasses key`, and four low beeps | `DEVICE_KEY` in `config.h` must be the same as `DEVICE_API_KEY` in the server's `AI/.env`. If that isn't set, leave `DEVICE_KEY` empty. After changing `AI/.env`, restart the server |

### Step 3: Microphone and camera

Both are on the board already. Type these in the Serial Monitor:

| Type | It does | Check |
|---|---|---|
| `m` | Records for 4 seconds. Speak right away | `Microphone:` with about 128000 bytes, then `200` and the words you said |
| `c` | Takes a picture and sends it | `Camera:` with some thousands of bytes, then `200` |

Without an AI key, this is also fine for now:

- `m` shows `503` and "OPEN_ROUTER_KEY is not set": the microphone heard something. `200` with empty text means that it heard nothing.
- `c` shows `OPEN_ROUTER_KEY%20is%20not%20set`: the picture itself worked.

The talk button (step 5) and walking mode (step 9) need the key. Put it in `AI/.env` as `OPEN_ROUTER_KEY`, then stop the server with Ctrl+C and start it again.

If you see "Camera error", push the camera's flat cable and the camera board in firmly.

### Step 4: Speaker

| Amplifier (MAX98357A) | XIAO |
|---|---|
| BCLK | D3 |
| LRC | D4 |
| DIN | D5 |
| VIN | 3V3 |
| GND | GND |

The speaker's two wires go to the amplifier's + and - outputs. **Never connect a speaker wire to GND.**

**Check:** press the board's **R** (reset) button. After connecting, it plays two beeps going up. Type `s`: it says "Hello. The speaker works."

| If | Then |
|---|---|
| No sound at all | Check BCLK, LRC and DIN first, they are easy to swap. If they are right, connect the amplifier's **SD** pin to 3V3 |
| The beeps play, but the voice is silent or distorted | The wiring is fine. Tell the team: the voice is 24000 Hz, which this amplifier may not support, so the code must change |
| The board restarts when it talks | The speaker takes too much power. Use an 8 ohm one |
| Too quiet | Go on for now. After step 5, say "Speak louder". Step 8 has another way |

### Step 5: Buttons

| Button | One side | Other side |
|---|---|---|
| Talk | D1 | GND |
| Repeat / Emergency | D10 | GND |

**Check:**

1. Type `i` without touching the buttons. Both show `up`. If `i` shows nothing, a button is wired as always pressed: on a button with four
   legs, use two that are diagonal.
2. **Talk:** hold it, wait for the beep, ask "What is this?", and let go. The Serial Monitor shows `Asking:`, and the glasses answer.
   Without the AI key they say that something is wrong.
3. **Repeat:** tap it. The last answer plays again.
4. **Emergency:** hold the repeat button for **3 seconds**. You hear one long beep, then three quick beeps going up, then "I alerted your guardian."
   The Serial Monitor shows `Alert 1 sent`, or a higher number. To see it on the laptop, open `http://localhost:8000/docs` and run `POST /api/auth/login` with the
   email and password from step 1. Copy the new `access_token`, click **Authorize**, paste it, and run `GET /api/alerts`.
5. **Emergency without Wi-Fi:** turn the Wi-Fi off, hold the repeat button for 3 seconds, then turn the Wi-Fi on again. The alert must
   still arrive. **This is the most important test.**

### Step 6: Light

Connect **D8 > resistor > long leg of the LED**, and the short leg to GND.

**Check:** it blinks while looking for the Wi-Fi, and stays on when connected.

### Step 7: GPS

The two data wires **cross over**: TX goes to RX.

| GPS module | XIAO |
|---|---|
| TX | D7 |
| RX | D6 |
| VCC | 3V3 |
| GND | GND |

The module must send at 9600 baud, which is normal for a NEO-6M.

**Check:** go outdoors, wait a few minutes, and type `i`. It shows `GPS: found` and your position. The first time can take 10 minutes or more. Indoors it
often finds nothing, and that is normal.

### Step 8: Battery

**A LiPo battery can catch fire if it is shorted or connected the wrong way round.** Measure + and - with a multimeter first; don't trust the wire colors.
Use one with a protection circuit, and never leave it charging alone during tests. Don't use a battery that is swollen, bent or punctured.

**Connect the battery last.** Do items 1 to 5 with USB unplugged and the battery not connected.

1. Find the wires you soldered to the BAT pads. The **-** pad is the one closer to the USB port. Compare it with the marks on the board.
2. Most slide switches have 3 legs. Use the **middle** leg and **one outer** leg, and leave the third empty. Find the off position with the multimeter: set to continuity, it
   must **not** beep between your two legs. Connect one of the two legs to **BAT+**, and leave the switch **off**.
3. For the battery level, connect **BAT+ > 220k > D0 > 220k > GND**. Take BAT+ on the board's side of the switch, so nothing drains
   the battery when it is off. **Never connect the battery directly to D0.**
4. With the multimeter, check that BAT+ and BAT- are not touching each other.
5. Solder the socket that fits the battery's plug: its **-** to BAT-, and its **+** to the free leg of the switch.
6. Check that + will meet + and - will meet -. **Some plugs are wired the other way round.** Then plug the battery in.

**Never cut both battery wires at once: that shorts the battery.** If you must cut them, cut one, cover it with tape, and then cut the other.

```
battery +  ---- switch ----+---- BAT+
                           |
                          220k
                           |
                           +---- D0
                           |
                          220k
                           |
battery -  ----------------+---- BAT-  (the same as GND)
```

**Check:**

1. Unplug USB and turn the switch on. The glasses start, and you hear the two beeps going up.
2. Turn the switch on, plug USB in, and type `i`. Measure the battery with the multimeter. The two values should be within about 200 mV.
3. The board's small red light **blinks** while charging, and is off when the battery is full. If it stays on without blinking and goes off
   after about 30 seconds, the battery isn't connected: check the switch and the wires.

**The switch must be on to charge.** When it is off, the battery is cut off from the charger too.

**Still too quiet?** Unplug USB and the battery. **First remove the wire between the amplifier's VIN and 3V3.** Then connect VIN to BAT+, on the board's side of the switch.
Check with the multimeter that BAT+ and 3V3 don't touch.

### Step 9: Walking mode

The camera must point slightly down, so the ground 1 to 5 meters ahead is in the picture. This needs the AI key.

**Check:**

1. Indoors, put a box on the floor. Hold the talk button and say "Start walking mode". Walk slowly toward the box: the glasses warn you.
2. Turn the Wi-Fi off. You hear two beeps going down (no server) and three beeps on the same tone (they can't see).
3. Turn the Wi-Fi on, and say "Stop walking mode".

It can be late or miss something. **Never test it near a road, stairs or a real hole, and never without a cane or a helper.**

### Step 10: Join the team's system

Until now you used your own laptop. Now the glasses connect to the team's laptop, which has the real data and the app.

1. **Same Wi-Fi.** Connect the team laptop, the guardian's phone and the glasses to the same 2.4 GHz Wi-Fi or hotspot, with internet.
2. **Server.** On the team laptop, start the server and write down the laptop's address (`ipconfig`).
3. **Glasses.** In `config.h`, change these and upload again:

   | Line | New value |
   |---|---|
   | `WIFI_NAME`, `WIFI_PASSWORD` | The Wi-Fi of the team laptop |
   | `SERVER_ADDRESS` | The team laptop's address |
   | `GLASSES_CODE` | The code on the QR label |
   | `DEVICE_KEY` | The glasses' secret key: the value of `DEVICE_API_KEY` in `AI/.env` on the team laptop |

   Ask the team for the key in person or in a private message, never on GitHub. If the key in `AI/.env` was changed, restart the server first.
4. **App.** The app must have the same laptop address: the team sets `BASE_URL` in `MyApplication/app/.env` and rebuilds the app.
5. **Pairing.** In the app, open the person's profile, tap **Pair smart glasses** (or **Change**, if glasses are already paired), and scan or
   type the code.

**Four low beeps mean that the server refuses the glasses, so an emergency can't reach anyone.** Check the key and the pairing before anyone wears them.

**Check:** you hear two beeps going up, typing `s` shows `Speaker: 200`, and the app shows the person as Online. Then do the [final test](#8-final-test).

The laptop's address can change when it joins the Wi-Fi again. The glasses and the app then can't find it. To prevent this, reserve the laptop's address in the
Wi-Fi router's settings.

### Step 11: Put it in the frame

1. **Unplug USB and take the battery out.** Solder the wires, and cover every joint with heat-shrink. Do step 2's `i` check again before you close anything.
2. Put the camera at the front, slightly down, with nothing in front of it. If the pictures are upside down, set `CAMERA_UPSIDE_DOWN` to `true` in `config.h`.
3. Leave a small opening for the microphone. It is on the camera board.
4. Keep the antenna away from the battery and metal, the GPS antenna facing the sky, and the speaker near the ear.
5. Don't press or bend the battery, and keep sharp parts and solder joints away from it. The board gets hot when the camera runs: leave an air gap or put heat-proof insulation between
   the board and the battery, and between the board and the skin.
6. Make the two buttons easy to tell apart by touch, for example with a raised dot on the emergency button. The wearer can't see them.
7. Keep the USB port reachable, for charging and for new code.
8. **Build the charging case last.** Ask the team for the manuscript's circuit diagrams (Figures 1 and 2), and don't wire it without them. They don't show the GPS
   module or the 220k resistors yet. The case only charges the glasses and needs no code. The 5 V goes only to the board's **5V** pin, through a 1N5817 diode with its stripe towards the board. If the team's diagram shows something else, ask first.
   Before the glasses touch the case, measure the pogo pins: about 4.6 to 5.1 V, with + and - on the right sides. If you measure 0 V, press the button on the IP5306 module and measure
   again within 30 seconds. It turns itself off when nothing is charging. If charging in the case stops early, tell the team: this may be the reason.
9. Do the [final test](#8-final-test). Then use the glasses for an hour, and feel the outside. A warm board is normal. Turn the glasses off if the
   battery gets more than slightly warm, or if any place that touches the skin is uncomfortable.

## 7. Settings and running the whole system

Three programs run at the same time, always in this order: **server, then glasses, then app**. Each has its own settings file with secrets. These files are **not on
GitHub**: everyone makes their own, and never puts them online or in a public chat.

| Program | Settings file | After a change |
|---|---|---|
| Server | `AI/.env` | Stop the server with Ctrl+C and start it again |
| Glasses | `glasses/gabai_glasses/config.h` | Upload the code again |
| Phone app | `MyApplication/app/.env` | Build and install the app again |

Three values must match, or nothing connects:

| Value | In the server | In the glasses | In the app |
|---|---|---|---|
| The laptop's address | (run `ipconfig`) | `SERVER_ADDRESS` | `BASE_URL` |
| The secret key | `DEVICE_API_KEY` | `DEVICE_KEY` | Not needed |
| The glasses' code | (saved when you pair) | `GLASSES_CODE` | Scanned or typed when pairing |

### Server settings: `AI/.env`

```env
DB_CONNECTION=sqlite:///./gabai.db
JWT_SECRET=a-long-random-text
OPEN_ROUTER_KEY=your-openrouter-key
DEVICE_API_KEY=another-long-random-text
CLIENT_ID=your-web-client-id.apps.googleusercontent.com
```

| Name | What it is for | Your own laptop | Team laptop |
|---|---|---|---|
| `DB_CONNECTION` | Where the data is saved. `sqlite:///./gabai.db` is a simple file. The team uses PostgreSQL: `postgresql://postgres:your-password@localhost:5432/gabai` | **Required** | **Required** |
| `JWT_SECRET` | Protects sign-ins. Any long random text. Changing it signs everyone out | **Required** | **Required** |
| `OPEN_ROUTER_KEY` | The AI: understanding speech, seeing and answering. From [openrouter.ai/keys](https://openrouter.ai/keys). The account needs credit | Required from step 5 | **Required** |
| `DEVICE_API_KEY` | The glasses' secret key. Any long random text | Leave it out | **Required** |
| `CLIENT_ID` | Sign in with Google in the app | Leave it out | **Required** |

For PostgreSQL, install it and create an empty database named `gabai`. The server makes the tables itself.

This makes a random text. Run it once for each secret:

```powershell
py -c "import secrets; print(secrets.token_hex(32))"
```

There are also optional settings, such as the AI model and the question limits. They are in [GUIDE.md](GUIDE.md#settings-files-env).

### Glasses settings: `config.h`

| Name | What to put | Required |
|---|---|---|
| `WIFI_NAME`, `WIFI_PASSWORD` | The 2.4 GHz Wi-Fi. Capital letters matter | Yes |
| `SERVER_ADDRESS` | The laptop's address, such as `192.168.1.50`, without `http://` | Yes |
| `SERVER_PORT` | `8000` | Yes |
| `GLASSES_CODE` | The code you paired | Yes |
| `DEVICE_KEY` | The same as `DEVICE_API_KEY`, or empty if the server has none | On the team's system |
| `CAMERA_UPSIDE_DOWN` | `true` only if the pictures are upside down | Leave `false` |
| `KEEP_CAMERA_ON` | `true` only if the camera works once and then fails. It empties the battery faster | Leave `false` |

### App settings: `MyApplication/app/.env`

```env
BASE_URL=http://192.168.1.50:8000/
CLIENT_ID=your-web-client-id.apps.googleusercontent.com
GOOGLE_MAP=your-google-maps-key
```

| Name | What to put | Required |
|---|---|---|
| `BASE_URL` | The laptop's address, with `http://` in front, `:8000` and a `/` at the end | Yes |
| `CLIENT_ID` | The same as in `AI/.env` | Only for Google sign-in. Email and password work without it |
| `GOOGLE_MAP` | A Google Maps key with **Maps SDK for Android** turned on | Only for the map |

### Run the server

1. Connect the laptop to the Wi-Fi, and run `ipconfig` to see its address.
2. Open PowerShell in the `AI` folder and run:

   ```powershell
   .venv\Scripts\python -m uvicorn app.main:app --host 0.0.0.0 --port 8000
   ```

3. Wait for `Uvicorn running on http://0.0.0.0:8000`. **Leave the window open.** Ctrl+C stops the server.

**Check:** `http://localhost:8000/docs` opens on the laptop, and the same page with the laptop's address opens on a phone.

`--host 0.0.0.0` is important: without it, only the laptop itself can reach the server.

### Run the glasses

1. Turn the switch on. The LED blinks, and then stays on when the Wi-Fi is connected.
2. Wait for **two beeps going up**. The glasses are ready.

They start by themselves every time they get power. You need the laptop's USB cable only to upload code or read the Serial Monitor.

### Run the phone app

You don't need the app until step 10, and the team can install it for you. To do it yourself:

1. Install the newest [Android Studio](https://developer.android.com/studio), and open the `MyApplication` folder with it. The first time, it downloads a lot.
2. In `MyApplication/app`, make a file named `.env` with the app settings above.
3. On an Android phone (Android 7 or newer), turn on **Developer options** and **USB debugging**. Connect it by USB, and allow the laptop on the phone.
4. Choose the phone at the top of Android Studio and press **Run**.
5. Connect the phone to the same Wi-Fi as the laptop. Open the app and allow notifications and location.
6. Tap **Sign up**, add the person who wears the glasses, open their profile, and tap **Pair smart glasses**.

The guardian must stay signed in, or the phone won't ring in an emergency.

### Run it without hardware

The simulator pretends to be the glasses. It needs a paired code and a running server. In a second PowerShell window, in the `AI` folder:

```powershell
.venv\Scripts\python simulate_glasses.py --code GABAI-SAMPLE1
```

Type what the wearer would say. Send a message from the app and it will announce it. `/sos folder` presses the
emergency button and sends the JPEGs in that folder as the live photo. `/walk folder` turns walking mode on and sends the
JPEGs one by one.
`/at 10.3236 123.9420` pretends that the GPS found this position, so you can test the map without a GPS module. If the server has a
`DEVICE_API_KEY`, the simulator reads it from `AI/.env` by itself.

## 8. Final test

Do this with the finished glasses on the team's system. **Don't let a blind person use them before every box is ticked.**

- [ ] Two beeps going up after switching on
- [ ] The app shows the person as Online, with a battery level that makes sense
- [ ] "What is this?" gets a spoken answer about what is in front of the camera
- [ ] A message sent from the app is announced, and read after answering "yes"
- [ ] "Tell Mama I am on my way" arrives in the app
- [ ] Holding the repeat button for 3 seconds makes the phone ring, with a moving photo
- [ ] Outdoors, the app shows the right place on the map
- [ ] Saying "Alert Mama" also makes the phone ring
- [ ] An emergency pressed while the Wi-Fi is off arrives after the Wi-Fi is back
- [ ] Walking mode warns about a box on the floor, and beeps three times when the Wi-Fi is off
- [ ] "Speak Bisaya" and "Speak English" change the language
- [ ] The glasses run on battery alone, charge again, and the battery stays cool
- [ ] The wearer can find and tell apart both buttons without help

## 9. Using and charging it

**Every day:**

1. Start the server on the laptop, and keep the laptop awake and plugged in.
2. Turn the glasses on. Wait for two beeps going up.
3. Check in the app that the person is Online and the battery is charged.
4. Test the emergency button regularly. Tell the guardian first.

**Charging:** plug in USB-C or use the case, with the glasses' switch **on**. It is slow. Charge while someone is awake and nearby, on a hard
surface such as tile, away from things that burn. **Don't charge while everyone sleeps, and never wear the glasses while they charge.** Unplug them when the red light goes off.

**Away from home**, the laptop must be on the same Wi-Fi, for example on a phone hotspot. The glasses know only the one Wi-Fi in `config.h`, so give the hotspot
that same name and password, or upload the code again. The laptop's address may also be different there.

**Care:** keep the glasses dry and wipe the camera with a soft cloth. If the battery swells, smells or gets hot, turn the glasses off, move them away from things that burn, and don't use the
battery again. Bring it to an electronics waste collection point.

## 10. If something doesn't work

Type `i` in the Serial Monitor first. It shows the Wi-Fi, memory, battery, GPS and buttons at once.

| Problem | Check |
|---|---|
| The board doesn't show up on the laptop | Use a USB **data** cable. Hold **B** while plugging in |
| Upload works, but nothing happens | Press **R** once. Set the Serial Monitor to 115200 |
| "Copy config.example.h..." error | `config.h` is missing in `glasses/gabai_glasses`, or is really named `config.h.txt` |
| "The module '.venv' could not be loaded" | You are not in the `AI` folder, or the Python folder is damaged. In the `AI` folder, run `py -3.13 -m venv .venv` and the `pip install` line of step 1 again |
| The server stops at once with a long error | Start it from the `AI` folder. The settings file must be named exactly `.env`, not `.env.txt` |
| The LED keeps blinking | Wi-Fi name or password wrong, or the Wi-Fi is 5 GHz |
| Two beeps going down | The server is off, the laptop sleeps, its address changed, or the firewall blocks port 8000 |
| Four low beeps | Wrong `DEVICE_KEY`, or the code isn't paired. Restart the server after changing `AI/.env` |
| It worked yesterday, not today | The laptop has a new address: run `ipconfig` and compare it with `SERVER_ADDRESS` |
| The glasses say that something is wrong | Read the Serial Monitor: `The server says:` shows the reason. Often the AI key has expired or has no credit |
| It doesn't hear well | Wait for the beep before speaking, and check that nothing covers the microphone |
| It refuses to look at anything | Someone mentioned an exam. Say "My exam is finished" |
| Pictures are dark, blurred or upside down | More light, hold still, clean the lens, or set `CAMERA_UPSIDE_DOWN` |
| The camera works once and then fails | Set `KEEP_CAMERA_ON` to `true` |
| No position | Go outdoors and wait. Check that TX and RX are crossed |
| Battery level is missing or wrong | The two 220k resistors on D0 |
| It doesn't charge | The switch must be on |
| It restarts by itself | Weak battery, loose power wire, or a 4 ohm speaker |
| The app shows Offline | The glasses haven't reached the server for 5 minutes |

**During an emergency that the server refuses** (four low beeps), the glasses keep trying. To stop them, let go of both buttons, then hold the talk button until you hear three beeps
going down. In every other case an emergency can't be stopped until it is sent.

**Don't switch the glasses off or press R before you hear three quick beeps going up.** An alert that isn't sent yet would be lost. While the glasses are trying, they beep every few
seconds and can't answer questions.

**Still stuck?** Send the team:

1. The number of the step, and what you did
2. Everything the Serial Monitor shows, or the full error if the upload failed
3. A clear photo of the wiring

Hide your Wi-Fi password if it is in the picture.

## 11. Technical details

Only for changing the code or writing your own.

### Files of the glasses' code

| File in `glasses/gabai_glasses` | What it has |
|---|---|
| `config.h` | Wi-Fi, server address, glasses code, secret key, two camera settings. You make it from `config.example.h` |
| `settings.h` | Pins and times. Change a pin here |
| `gabai_glasses.ino` | What happens for each button, in walking mode and in an emergency |
| `controls.cpp` | Buttons, light, battery, GPS |
| `camera.cpp`, `sound.cpp` | Camera; microphone and speaker |
| `gabai_api.cpp` | Everything sent to the server and played back |

### Test letters in the Serial Monitor

| Letter | Tests | Request it sends |
|---|---|---|
| `i` | Shows Wi-Fi, memory, battery, GPS and buttons | None |
| `s` | Speaker | `POST /api/ai_conversations/CODE/speak` with `{"text": "Hello"}` |
| `m` | Microphone, for 4 seconds | `POST /api/ai_conversations/CODE/listen` with one part named `audio` |
| `c` | Camera | `POST /api/ai_conversations/CODE/voice` with only a picture |

### Numbers

| What | Value |
|---|---|
| Microphone | 16000 Hz, 16-bit, mono, at most 60 seconds |
| Speaker | The rate in the WAV that arrives, normally 24000 Hz |
| Pictures | JPEG, 1024x768, or 640x480 in walking mode |
| Pictures kept while a button is held | The newest 8, one every 200 ms |
| Emergency hold | 3 seconds |
| Status | Every 60 seconds |
| Asking for announcements | Every 5 seconds, or 15 when idle |
| Longest wait | 60 seconds for an answer, 10 for an alert or a walking picture |
| Oldest GPS position sent | 2 minutes |
| Battery level | 4.18 V or more is 100%, 3.79 V is 45%, 3.3 V is 0% |

### What the firmware must do

The code in `glasses` already does all of this. The buttons use the chip's own pull-ups (`INPUT_PULLUP`): pressed reads LOW.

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
| `image` | JPEG, at most 5 MB. 1024x768 is a good size |
| `frames` | Optional: up to 20 JPEGs taken while the button was held, oldest first. If the wearer asks for help, they become the emergency's live photo; otherwise they are thrown away |
| `latitude`, `longitude` | Optional, together |
| `battery_level` | Optional, 0-100 |

```
POST /api/ai_conversations/GABAI-7F3K2/voice HTTP/1.1
Host: 192.168.1.50:8000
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

**Idle.** Every `204` from `/announcement` carries `X-Check-Seconds`: how long to wait before asking again (5, or 15
after two quiet minutes, when `X-Idle` is `1`). A `200` doesn't have it. Keep the microphone and camera off while idle (in walking mode the camera stays on). These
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
To turn it on without speaking: `POST /api/ai_conversations/CODE/walking` with `{"on": true, "minutes": 5}`. It still needs the AI key: without it,
walking mode turns itself off at the first picture.

**Emergency.** Like a Live Photo, the app shows the moments before and after, not only one picture:

1. Repeat button goes **down**: turn the camera on and keep the last 8 JPEGs in PSRAM, one every 200 ms.
   If the button comes up before 3 seconds, throw them away and do the normal repeat.
2. At 3 seconds: send the alert **at once, without pictures**. If it fails, keep trying until the server
   answers `201`. Tell the wearer with a beep.
3. Take 8 more pictures, then send all 16 to `live-photo` as `multipart/form-data`, every part named
   `frames`, oldest first, plus `frame_ms` = `200`. If this fails, try again; the alert is already out.

The code uses 1024x768 at JPEG quality 12. 16 pictures fit in the 8 MB of PSRAM. If the camera can't keep up
with 5 a second, send the real gap in `frame_ms` (50-1000). A picture cut short is left out by the server.
A few seconds later the AI writes what seems to be happening, any danger, and signs or landmarks that help find
the person. The alert doesn't wait for it.

**Emergency and status** are JSON (`Content-Type: application/json`):

```json
{"title": "Emergency button pressed", "latitude": 10.3236, "longitude": 123.9420}
{"battery_level": 87, "latitude": 10.3236, "longitude": 123.9420}
```

`status` answers `{"volume": 60, "waiting_messages": 0, "walking": false, "look_seconds": 3}`.

Interactive pages for trying each request: `http://localhost:8000/docs`

### Security

- Every request carries the secret key, but **nothing is encrypted**. Use only a Wi-Fi you trust.
- Anyone with the board and a USB cable can read the Wi-Fi password and the key out of it. If glasses are lost, change `DEVICE_API_KEY` and the Wi-Fi password.
- After changing `DEVICE_API_KEY`, restart the server, upload the new `DEVICE_KEY` to every pair of glasses, and test the emergency button.

## 12. Words explained

| Word | Meaning |
|---|---|
| **Firmware** | The code that runs on the glasses' board |
| **Server** | The program on the laptop that answers the glasses and the app |
| **ESP32-S3** | The chip on the XIAO board, with Wi-Fi |
| **GPIO** | The chip's own number for a pin. D1 on the board is GPIO 2 in the code |
| **PSRAM** | Extra memory on the board, needed for the recording and pictures |
| **I2S** | The three wires that carry digital sound to the amplifier: BCLK, LRC and DIN |
| **UART, TX, RX** | A simple two-wire connection. TX sends and RX receives, so TX goes to RX |
| **Baud** | The speed of such a connection. The GPS uses 9600, the Serial Monitor 115200 |
| **Serial Monitor** | The window in the Arduino IDE that shows the board's messages |
| **IP address** | A device's number on the Wi-Fi, such as `192.168.1.50` |
| **Port 8000** | The door on the laptop where the server listens |
| **Pairing** | Telling the server which person wears the glasses with this code |
| **API key** | A secret password for a program. Never share it publicly |
| **LiPo** | The flat rechargeable battery |
| **Pogo pins** | Spring contacts that charge the glasses in the case |
