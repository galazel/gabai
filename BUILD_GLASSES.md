# Build the GABAI glasses, step by step

This is for the person building the hardware. Do the steps in order, and go on only when a step's **check** works. That way,
when something fails, you know which part it is.

The code is already written, in `glasses/gabai_glasses`. It was tested on a laptop with pretend parts, but **never on a real
board**, so expect small fixes. [HARDWARE.md](HARDWARE.md) has the details: all parts, how the server is used, and the charging case.

| Step | What you add | You need |
|---|---|---|
| [1](#step-1-prepare-the-laptop) | The server on your laptop | Laptop |
| [2](#step-2-put-the-code-on-the-board) | The code on the bare board | XIAO ESP32-S3 Sense, antenna, USB-C data cable |
| [3](#step-3-microphone-and-camera) | Microphone and camera test | Nothing more, they are on the board |
| [4](#step-4-speaker) | Speaker | MAX98357A amplifier, 8 ohm speaker, breadboard, jumper wires, pin headers, soldering iron |
| [5](#step-5-buttons) | Two buttons | 2 push buttons |
| [6](#step-6-light) | Light | LED and its resistor |
| [7](#step-7-gps) | GPS | GPS module |
| [8](#step-8-battery) | Battery and switch | Protected 3.7 V LiPo, slide switch, two 220k resistors, multimeter |
| [9](#step-9-walking-mode) | Walking mode test | A box to put on the floor |
| [10](#step-10-join-the-teams-system) | The team's server and app | Team laptop and phone |
| [11](#step-11-put-it-in-the-frame) | The frame and charging case | 3D-printed frame, case parts |

Before step 4, solder pin headers to the XIAO and the modules if they have none, and one wire to each of the two **BAT** pads under the
XIAO (cover the free ends with tape). You can't reach those pads later. Then use a breadboard for steps 4 to 8, and solder the rest in step 11.

**Unplug the USB cable and the battery before you change or solder any wire.**

## Step 1: Prepare the laptop

The glasses do nothing alone. They send sound and pictures to a server on a laptop, which answers.

1. Follow [Set it up on your own laptop](HARDWARE.md#set-it-up-on-your-own-laptop) in HARDWARE.md. At the end, the server is
   running and the code `GABAI-SAMPLE1` is paired.
2. Connect the laptop to a **2.4 GHz** Wi-Fi or phone hotspot. The board can't see 5 GHz.
3. Run `ipconfig` and write down the **IPv4 Address** of the Wi-Fi, for example `192.168.1.7`.
4. If Windows asks whether Python may use the network, allow it.

**Check:** on a phone on the same Wi-Fi, open `http://192.168.1.7:8000/docs`, with your own address. A page titled
"GABAI API" opens. If it doesn't, the glasses can't connect either: allow port 8000 in Windows Firewall.

Leave the server running, and don't let the laptop sleep, in all the next steps.

## Step 2: Put the code on the board

Use only the board for now, powered by USB. No battery yet.

1. Attach the Wi-Fi antenna. Check that the camera board is clicked onto the main board, and that the SD card slot is empty.
2. In `glasses/gabai_glasses`, copy `config.example.h` and name the copy `config.h`. Fill in:

   | Line | Value |
   |---|---|
   | `WIFI_NAME`, `WIFI_PASSWORD` | The 2.4 GHz Wi-Fi |
   | `SERVER_ADDRESS` | The laptop's address from step 1 |
   | `GLASSES_CODE` | `GABAI-SAMPLE1` |
   | `DEVICE_KEY` | Leave it empty on your own laptop. The team's system needs it in step 10 |

   Never upload `config.h` to GitHub. It has your Wi-Fi password.
3. Install the [Arduino IDE](https://www.arduino.cc/en/software). In **File > Preferences > Additional boards manager URLs**, paste:

   ```
   https://espressif.github.io/arduino-esp32/package_esp32_index.json
   ```

4. In **Tools > Board > Boards Manager**, search `esp32` and install **esp32 by Espressif Systems**, version 3.3.x. It is a big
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

## Step 3: Microphone and camera

Both are on the board already. Type these in the Serial Monitor:

| Type | It does | Check |
|---|---|---|
| `m` | Records for 4 seconds. Speak right away | `Microphone:` with about 128000 bytes, then `200` and the words you said |
| `c` | Takes a picture and sends it | `Camera:` with some thousands of bytes, then `200` |

Without an AI key, this is also fine for now:

- `m` shows `503` and "OPEN_ROUTER_KEY is not set": the microphone heard something. `200` with empty text means that it heard nothing.
- `c` shows `OPEN_ROUTER_KEY%20is%20not%20set`: the picture itself worked.

Steps 5 and 9 need the key. Ask the team for one, or make your own at [openrouter.ai](https://openrouter.ai/keys). Put it in `AI/.env` as
`OPEN_ROUTER_KEY`, then stop the server with Ctrl+C and start it again. Never put it on GitHub or in a public chat.

If you see "Camera error", push the camera's flat cable and the camera board in firmly.

## Step 4: Speaker

| Amplifier (MAX98357A) | XIAO |
|---|---|
| BCLK | D3 |
| LRC | D4 |
| DIN | D5 |
| VIN | 3V3 |
| GND | GND |

The speaker's two wires go to the amplifier's + and - outputs. **Never connect a speaker wire to GND.**

**Check:** press the board's **R** (reset) button. After connecting, it plays two beeps going up. Type `s`: it says "Hello. The speaker works."

No sound? Check BCLK, LRC and DIN first, they are easy to swap. If they are right, connect the amplifier's **SD** pin to 3V3.

| If | Then |
|---|---|
| The beeps play, but the voice is silent or distorted | The wiring is fine. Tell the team: the voice is 24000 Hz, which this amplifier doesn't officially support, so the code must change |
| The board restarts when it talks | The speaker takes too much power. Use an 8 ohm one |

## Step 5: Buttons

| Button | One side | Other side |
|---|---|---|
| Talk | D1 | GND |
| Repeat / Emergency | D10 | GND |

No resistors are needed.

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
   still arrive. This is the most important test.

## Step 6: Light

Connect **D8 > resistor > long leg of the LED**, and the short leg to GND. A resistor of 220 to 1000 ohm is fine.

**Check:** it blinks while looking for the Wi-Fi, and stays on when connected. It doesn't show charging: the board has its own small red
light for that.

## Step 7: GPS

The two data wires **cross over**: TX goes to RX.

| GPS module | XIAO |
|---|---|
| TX | D7 |
| RX | D6 |
| VCC | 3V3 |
| GND | GND |

The module must send at 9600 baud, which is normal for a NEO-6M.

**Check:** go outdoors, wait a few minutes, and type `i`. It shows `GPS: found` and your position. Indoors it often finds nothing, and that is normal.

## Step 8: Battery

**A LiPo battery can catch fire if it is shorted or connected the wrong way round.** Measure + and - with a multimeter first; don't trust the wire colors.
Use one with a protection circuit, and never leave it charging alone during tests.

**Connect the battery last.** Do items 1 to 4 with USB unplugged and the battery not connected.

1. Find the wires you soldered to the BAT pads. The **-** pad is the one closer to the USB port. Compare it with the marks on the board.
2. Connect one side of the slide switch to **BAT+**, and turn the switch **off**.
3. For the battery level, connect **BAT+ > 220k > D0 > 220k > GND**. Take BAT+ on the board's side of the switch, so nothing drains
   the battery when it is off. **Never connect the battery directly to D0.** It would damage the board.
4. With the multimeter, check that BAT+ and BAT- are not touching each other.
5. Now connect the battery: **-** to BAT-, and **+** to the free side of the switch.

**Check:**

1. Unplug USB and turn the switch on. The glasses start, and you hear the two beeps going up.
2. Turn the switch on, plug USB in, and type `i`. Measure the battery with the multimeter. The two values should be within about 200 mV.
3. The board's small red light **blinks** while charging, and is off when the battery is full. If it stays on without blinking and goes off
   after about 30 seconds, the battery isn't connected: check the switch and the wires.

**The switch must be on to charge.** When it is off, the battery is cut off from the charger too.

## Step 9: Walking mode

The camera must point slightly down, so the ground 1 to 5 meters ahead is in the picture. This needs the AI key.

**Check:**

1. Indoors, put a box on the floor. Hold the talk button and say "Start walking mode". Walk slowly toward the box: the glasses warn you.
2. Turn the Wi-Fi off. You hear two beeps going down (no server) and three beeps (they can't see).
3. Turn the Wi-Fi on, and say "Stop walking mode".

It can be late or miss something. **Never test it near a road, stairs or a real hole, and never without a cane or a helper.**

## Step 10: Join the team's system

1. On the team laptop, start the server and write down the laptop's address.
2. In `config.h`, change the Wi-Fi, `SERVER_ADDRESS`, and `GLASSES_CODE` to the code on the QR label. In `DEVICE_KEY`, put the glasses'
   secret key: the value of `DEVICE_API_KEY` in `AI/.env` on the team laptop. Ask the team for it in person or in a private message, never
   on GitHub. Upload again. If the key in `AI/.env` was changed, stop the server with Ctrl+C and start it again first.
3. In the app, open the person's profile, tap **Pair smart glasses** (or **Change**, if glasses are already paired), and scan or
   type the code.

**Four low beeps mean that the server refuses the glasses, so an emergency can't reach anyone.** Check the key and the pairing
(step 2's table) before anyone wears them.

**Check:**

- [ ] You hear two beeps going up, and typing `s` shows `Speaker: 200`
- [ ] The person shows as Online, with the battery level
- [ ] A message sent from the app is announced, and read after you answer "yes"
- [ ] "Tell Mama I am on my way" arrives in the app
- [ ] Holding the repeat button for 3 seconds makes the phone ring, with a moving photo and the place on the map
- [ ] Saying "Speak Bisaya" changes the language of the glasses

## Step 11: Put it in the frame

1. Solder the wires, and cover every joint with heat-shrink. Do step 2's `i` check again before you close anything.
2. Put the camera at the front, slightly down, with nothing in front of it. If the pictures are upside down, set `CAMERA_UPSIDE_DOWN` to `true` in `config.h`.
3. Keep the antenna away from the battery and metal, the GPS antenna facing the sky, and the speaker near the ear.
4. Don't press or bend the battery, and keep sharp parts and solder joints away from it.
5. Make the two buttons easy to tell apart by touch, for example with a raised dot on the emergency button. The wearer can't see them.
6. Build the charging case last. Ask the team for the manuscript's circuit diagrams (Figures 1 and 2), and don't wire it without them. The
   parts are in [HARDWARE.md](HARDWARE.md#hardware-list). It needs no code.
7. Do all the checks of step 10 again. Then use the glasses for an hour, and feel whether the board or battery gets hot. If it does, turn them off.

## If you get stuck

Send the team:

1. The number of the step, and what you did
2. Everything the Serial Monitor shows, or the full error if the upload failed
3. A clear photo of the wiring

Hide your Wi-Fi password if it is in the picture. To change a pin, edit it in `glasses/gabai_glasses/settings.h`. The beeps are explained in
[HARDWARE.md](HARDWARE.md#put-the-code-on-the-glasses).
