/*
  GABAI smart glasses, for the Seeed XIAO ESP32-S3 Sense.

  Hold the talk button and speak: the glasses send the recording and pictures to the server, and
  play the answer. Tap the repeat button to hear it again; hold it for 3 seconds for an emergency.
  The server does the listening, thinking and speaking. See HARDWARE.md for the wiring and setup.

  Before uploading: copy config.example.h to config.h and fill it in.
  In the Arduino IDE choose the board "XIAO_ESP32S3" and PSRAM "OPI PSRAM".
*/
#include <WiFi.h>

#include "camera.h"
#include "controls.h"
#include "gabai_api.h"
#include "settings.h"
#include "sound.h"

static bool reachable = false;      // the server answered last time
static uint32_t checkedAt = 0, statusAt = 0, lookedAt = 0, cantSeeAt = 0;
static bool cantSee = false;

/** Tells the wearer once when the server is lost, and once when it is back. */
static void note(int result) {
  if (result == STOPPED) return;
  bool now = result != NO_ANSWER;
  if (now == reachable) return;
  reachable = now;
  Serial.println(now ? "Connected to the server" : "The server can't be reached");
  if (now) beepConnected();
  else beepProblem();
}

static bool due(uint32_t &last, uint32_t every) {
  if (last != 0 && millis() - last < every) return false;
  last = max((uint32_t)1, (uint32_t)millis());
  return true;
}

static void wait(uint32_t ms) {
  uint32_t from = millis();
  while (millis() - from < ms) {
    tick();
    delay(5);
  }
}

// ---------------------------------------------------------------- talk button

static void talk() {
  Pictures pictures;
  bool listening = startRecording();
  cameraOn();
  uint32_t takenAt = 0;
  uint32_t from = millis();
  while (isDown(TALK) && !emergencyPending() && millis() - from < 60000) {
    if (due(takenAt, PICTURE_EVERY_MS)) takePicture(pictures, BURST);
    tick();
    delay(5);
  }
  size_t size = listening ? stopRecording() : 0;
  if (pictures.empty()) takePicture(pictures, BURST);
  if (!walkingMode) cameraOff();
  while (isDown(TALK) && !emergencyPending()) wait(10);   // held for more than a minute
  if (!emergencyPending() && (size > 0 || !pictures.empty())) {
    Serial.printf("Asking: %.1f s of sound, %u pictures\n", size / 2.0 / MIC_RATE, (unsigned)pictures.size());
    int result = askAssistant(recording(), size, pictures);
    if (result == NO_ANSWER && !reachable) beepProblem();   // note() stays quiet the second time
    note(result);
  }
  drop(pictures);
  checkedAt = millis();
}

// ---------------------------------------------------------------- repeat and emergency button

/** Like a live photo: the pictures from just before the alert, and from just after it. */
static void emergency(Pictures &pictures) {
  Serial.println("EMERGENCY");
  beepEmergency();
  int alertId = -1;
  int result = sendAlert(alertId);   // first, without pictures: nothing may delay it

  uint32_t from = millis();
  int taken = 0;
  for (; taken < BURST; taken++) {
    uint32_t next = from + taken * PICTURE_EVERY_MS;
    while ((int32_t)(next - millis()) > 0) { tick(); delay(2); }
    if (!takePicture(pictures, 2 * BURST)) break;
  }
  uint32_t frameMs = taken > 1 ? (millis() - from) / (taken - 1) : PICTURE_EVERY_MS;
  if (!walkingMode) cameraOff();

  while (result == NO_ANSWER || result >= 500) {   // keep trying until the server has it
    beepProblem();
    wait(3000);
    result = sendAlert(alertId);
  }
  if (result != 201) {   // these glasses aren't paired, so there is nobody to alert
    beepProblem();
    drop(pictures);
    return;
  }
  Serial.printf("Alert %d sent\n", alertId);
  beepAlertSent();
  for (int tries = 0; tries < 5 && !pictures.empty(); tries++) {
    result = sendLivePhoto(alertId, pictures, frameMs);
    if (result > 0 && result < 500) break;
    wait(2000);
  }
  drop(pictures);
  // Said in full even if the button is still held down: a frightened child may not let go.
  note(speak("I alerted your guardian. If you can, stay where you are.", false));
}

static void repeatButton() {
  Pictures pictures;
  uint32_t from = millis(), takenAt = 0;
  bool started = false;
  while (isDown(REPEAT) && !emergencyPending()) {
    if (!started && millis() - from > 300) {   // held longer than a tap: this may be an emergency
      cameraOn();
      started = true;
    }
    if (started && due(takenAt, PICTURE_EVERY_MS)) takePicture(pictures, BURST);
    tick();
    delay(5);
  }
  if (takeEmergency()) {
    takeRepeatTap();
    cameraOn();   // still off if the glasses were busy while the button was held
    emergency(pictures);
  } else {
    drop(pictures);
    if (!walkingMode) cameraOff();
  }
}

// ---------------------------------------------------------------- walking mode

static void lookAhead() {
  Pictures pictures;
  int result = NO_ANSWER;
  if (cameraOn(true) && takePicture(pictures, 1)) result = look(pictures[0]);
  drop(pictures);
  if (result == STOPPED) return;
  bool failed = result == NO_ANSWER || result >= 400;
  // The wearer must know when nothing is watching: silence would sound like a clear way.
  if (!failed) cantSee = false;
  else if (!cantSee || millis() - cantSeeAt > BLIND_BEEP_EVERY_MS) {
    cantSee = true;
    cantSeeAt = millis();
    Serial.println("Walking mode can't see");
    beepCantSee();
  }
}

// ---------------------------------------------------------------- trying one part at a time, from the Serial Monitor

static void tryPart(char part) {
  if (part == 's') {
    Serial.printf("Speaker: %d\n", speak("Hello. The speaker works."));
  } else if (part == 'm') {
    Serial.println("Speak now, for 4 seconds");
    if (!startRecording()) return;
    wait(4000);
    String heard;
    size_t size = stopRecording();
    int result = whatWasHeard(recording(), size, heard);
    Serial.printf("Microphone: %u bytes, %d %s\n", (unsigned)size, result, heard.c_str());
  } else if (part == 'c') {
    Pictures pictures;
    if (cameraOn() && takePicture(pictures, 1)) {
      Serial.printf("Camera: %u bytes, %d\n", (unsigned)pictures[0].size, askAssistant(nullptr, 0, pictures));
    }
    cameraOff();
    drop(pictures);
  } else if (part == 'i') {
    double latitude = 0, longitude = 0;
    bool fix = position(latitude, longitude);
    Serial.printf("Wi-Fi: %s, address %s, signal %d\n", WiFi.status() == WL_CONNECTED ? "connected" : "NOT connected",
                  WiFi.localIP().toString().c_str(), (int)WiFi.RSSI());
    Serial.printf("PSRAM: %u bytes free\n", (unsigned)ESP.getFreePsram());
    Serial.printf("Battery: %d mV, %d%%\n", batteryMillivolts(), batteryLevel());
    Serial.printf("GPS: %s %.6f, %.6f\n", fix ? "found" : "no position yet (try outdoors)", latitude, longitude);
    Serial.printf("Buttons: talk %s, repeat %s\n", isDown(TALK) ? "down" : "up", isDown(REPEAT) ? "down" : "up");
  } else if (part > ' ') {
    Serial.println("s = speaker, m = microphone, c = camera, i = Wi-Fi, battery, GPS and buttons");
  }
}

// ---------------------------------------------------------------- start

void setup() {
  Serial.begin(115200);
  delay(500);
  Serial.println("GABAI glasses " GLASSES_CODE);
  if (!psramFound()) {
    Serial.println("PSRAM is off. In the Arduino IDE: Tools > PSRAM > OPI PSRAM, then upload again.");
  }
  startSound();
  startControls();
  WiFi.mode(WIFI_STA);
  WiFi.begin(WIFI_NAME, WIFI_PASSWORD);
}

void loop() {
  if (isDown(REPEAT) || emergencyPending()) {
    repeatButton();
  } else if (takeRepeatTap()) {
    note(sayAgain());
  } else if (isDown(TALK)) {
    talk();
  } else if (Serial.available()) {
    tryPart(Serial.read());
  } else if (due(checkedAt, checkEveryMs)) {
    note(checkAnnouncement());
  } else if (due(statusAt, STATUS_EVERY_MS)) {
    note(sendStatus());
  } else if (walkingMode && due(lookedAt, lookEveryMs)) {   // last: it is almost always due
    lookAhead();
  }
  if (!walkingMode) {
    cantSee = false;
    if (!isDown(REPEAT)) cameraOff();
  }
  tick();
  delay(5);
}
