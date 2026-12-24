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

enum { STARTING, LOST, REFUSED, WORKING };
static int server = STARTING;       // WORKING only if it could take an alert right now
static uint32_t checkedAt = 0, statusAt = 0, lookedAt = 0, cantSeeAt = 0, refusedAt = 0;
static bool cantSee = false;

/** The server is there but doesn't accept these glasses: a wrong DEVICE_KEY, or not paired yet. */
static bool isRefused(int result) { return result == 401 || result == 404; }

/**
 * Tells the wearer when the server is lost and when it is back. While it refuses the glasses nobody
 * can be alerted, so they never sound connected then, and say so again and again.
 * True if it made a sound.
 */
static bool note(int result) {
  if (result == STOPPED) return false;
  int now = result == NO_ANSWER || result >= 500 ? LOST : isRefused(result) ? REFUSED : WORKING;
  if (now == LOST && server == STARTING && millis() < WIFI_START_MS) return false;   // the Wi-Fi needs a moment
  if (now == server && !(now == REFUSED && millis() - refusedAt > REFUSED_BEEP_EVERY_MS)) return false;
  server = now;
  if (now == WORKING) {
    Serial.println("Connected to the server");
    beepConnected();
  } else if (now == REFUSED) {
    Serial.println("The server refuses these glasses. 401: check DEVICE_KEY in config.h. 404: pair them in the app.");
    refusedAt = millis();
    beepRefused();
  } else {
    Serial.println(result == NO_ANSWER ? "The server can't be reached" : "The server has a problem");
    beepProblem();
  }
  return true;
}

/** After the wearer pressed a button: a failure never ends in silence. */
static void noteAnswer(int result) {
  bool failed = result == NO_ANSWER || result >= 400;
  bool told = note(result) && server != WORKING;
  if (!failed || told) return;
  if (isRefused(result)) beepRefused();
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
  bool camera = cameraOn();
  uint32_t takenAt = 0;
  uint32_t from = millis();
  while (isDown(TALK) && !emergencyPending() && millis() - from < 60000) {
    if (camera && due(takenAt, PICTURE_EVERY_MS)) camera = takePicture(pictures, BURST);
    tick();
    delay(5);
  }
  size_t size = listening ? stopRecording() : 0;
  if (camera && pictures.empty() && !emergencyPending()) takePicture(pictures, BURST);
  if (!walkingMode) cameraOff();
  while (isDown(TALK) && !emergencyPending()) wait(10);   // held for more than a minute
  if (!emergencyPending() && (size > 0 || !pictures.empty())) {
    Serial.printf("Asking: %.1f s of sound, %u pictures\n", size / 2.0 / MIC_RATE, (unsigned)pictures.size());
    int result = askAssistant(recording(), size, pictures);
    noteAnswer(result);
  }
  drop(pictures);
  checkedAt = millis();
}

// ---------------------------------------------------------------- repeat and emergency button

/**
 * Waits before the next try. True if the wearer wants to stop: the talk button is held for 3 seconds.
 * Only a press that began during the emergency counts, so gripping both buttons can't stop it.
 */
static bool waitOrStop(uint32_t ms, bool &released, uint32_t &heldSince) {
  uint32_t from = millis();
  while (millis() - from < ms) {
    if (!isDown(TALK)) {
      released = true;
      heldSince = 0;
    } else if (released) {
      if (heldSince == 0) heldSince = max((uint32_t)1, (uint32_t)millis());
      if (millis() - heldSince >= STOP_HOLD_MS) return true;
    }
    tick();
    delay(5);
  }
  return false;
}

static void alertSent(int alertId) {
  Serial.printf("Alert %d sent\n", alertId);
  beepAlertSent();
}

/**
 * Like a live photo: the pictures from just before the alert, and from just after it.
 * `camera` is false if it has just failed: trying again would only cost time.
 */
static void emergency(Pictures &pictures, bool camera) {
  Serial.println("EMERGENCY");
  bool released = !isDown(TALK);
  uint32_t heldSince = 0;
  beepEmergency();
  int alertId = -1;
  int result = sendAlert(alertId);   // first, before the camera is touched: nothing may delay it
  if (result == 201) alertSent(alertId);

  camera = camera && cameraOn();   // still off if the glasses were busy while the button was held
  uint32_t from = millis();
  int taken = 0;
  for (; camera && taken < BURST; taken++) {
    uint32_t next = from + taken * PICTURE_EVERY_MS;
    while ((int32_t)(next - millis()) > 0) { tick(); delay(2); }
    if (!takePicture(pictures, 2 * BURST)) break;
  }
  uint32_t frameMs = taken > 1 ? (millis() - from) / (taken - 1) : PICTURE_EVERY_MS;
  if (!walkingMode) cameraOff();

  while (result != 201) {   // keep trying until the server has it, whatever the reason
    bool refused = result >= 400 && result < 500;
    if (refused) beepRefused();
    else beepProblem();
    // Only when nobody can be alerted until something is repaired may the wearer stop it.
    if (waitOrStop(3000, released, heldSince) && refused) {
      Serial.println("Emergency stopped: nobody was alerted");
      beepStopped();
      server = REFUSED;
      refusedAt = millis();
      drop(pictures);
      while (isDown(TALK) && !emergencyPending()) wait(10);
      return;
    }
    result = sendAlert(alertId);
    if (result == 201) alertSent(alertId);
  }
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
  bool started = false, camera = false;
  while (isDown(REPEAT) && !emergencyPending()) {
    if (!started && millis() - from > 300) {   // held longer than a tap: this may be an emergency
      camera = cameraOn();
      started = true;
    }
    if (camera && due(takenAt, PICTURE_EVERY_MS)) camera = takePicture(pictures, BURST);
    tick();
    delay(5);
  }
  if (takeEmergency()) {
    takeRepeatTap();
    emergency(pictures, camera || !started);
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
    noteAnswer(sayAgain());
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
