#include "controls.h"

#include <WiFi.h>

// ---------------------------------------------------------------- buttons
// Read in a task of their own, so an emergency is noticed even while the Wi-Fi is stuck.

static volatile bool down[2] = {false, false};
static volatile bool repeatTapped = false;
static volatile bool emergency = false;

static void watchButtons(void *) {
  const int pins[2] = {PIN_TALK, PIN_REPEAT};
  int steady[2] = {0, 0};
  uint32_t repeatSince = 0;
  bool wasEmergency = false;
  for (;;) {
    for (int i = 0; i < 2; i++) {
      bool pressed = digitalRead(pins[i]) == LOW;
      steady[i] = pressed == down[i] ? 0 : steady[i] + 1;
      if (steady[i] < 3) continue;   // 30 ms, so a bouncing contact counts once
      steady[i] = 0;
      if (i == REPEAT) {
        if (pressed) {
          repeatSince = millis();
          wasEmergency = false;
        } else if (!wasEmergency) {
          repeatTapped = true;
        }
      }
      down[i] = pressed;
    }
    if (down[REPEAT] && !wasEmergency && millis() - repeatSince >= EMERGENCY_HOLD_MS) {
      wasEmergency = true;
      emergency = true;
    }
    delay(10);
  }
}

bool isDown(Button button) { return down[button]; }

bool takeRepeatTap() {
  bool was = repeatTapped;
  repeatTapped = false;
  return was;
}

bool emergencyPending() { return emergency; }

bool takeEmergency() {
  bool was = emergency;
  emergency = false;
  return was;
}

bool interrupted() { return down[TALK] || down[REPEAT] || emergency; }

// ---------------------------------------------------------------- battery

int batteryMillivolts() {
  uint32_t total = 0;
  for (int i = 0; i < 16; i++) total += analogReadMilliVolts(PIN_BATTERY);
  return total / 16 * 2;   // the two equal resistors halve it
}

int batteryLevel() {
  // A LiPo's voltage drops slowly, then quickly near the end.
  static const int table[][2] = {{4180, 100}, {4000, 85}, {3870, 65}, {3790, 45}, {3730, 25}, {3650, 12}, {3500, 5}, {3300, 0}};
  int mv = batteryMillivolts();
  if (mv < 2500 || mv > 5000) return -1;
  if (mv >= table[0][0]) return 100;
  for (int i = 1; i < 8; i++) {
    if (mv >= table[i][0]) {
      return map(mv, table[i][0], table[i - 1][0], table[i][1], table[i - 1][1]);
    }
  }
  return 0;
}

// ---------------------------------------------------------------- GPS

static HardwareSerial gps(1);
static char line[100];
static size_t lineLength = 0;
static double lastLatitude, lastLongitude;
static uint32_t fixAt = 0;
static bool hasFix = false;

/** "1019.4180", "N" is 10 degrees and 19.4180 minutes north. */
static double toDegrees(const char *text, char side) {
  double raw = atof(text);
  int whole = (int)(raw / 100);
  double value = whole + (raw - whole * 100) / 60;
  return side == 'S' || side == 'W' ? -value : value;
}

/** Understands the RMC sentence: $GPRMC,time,A,latitude,N,longitude,E,... */
static void readSentence(char *text) {
  char *star = strchr(text, '*');
  if (text[0] != '$' || star == nullptr) return;
  uint8_t sum = 0;
  for (char *c = text + 1; c < star; c++) sum ^= *c;
  if (sum != strtol(star + 1, nullptr, 16)) return;   // damaged on the way
  if (strncmp(text + 3, "RMC,", 4) != 0) return;
  char *fields[7];
  int count = 0;
  for (char *c = text; count < 7 && c != nullptr; count++) {
    fields[count] = c;
    c = strchr(c, ',');
    if (c != nullptr) *c++ = 0;
  }
  if (count < 7 || fields[2][0] != 'A' || !fields[3][0] || !fields[5][0]) return;
  lastLatitude = toDegrees(fields[3], fields[4][0]);
  lastLongitude = toDegrees(fields[5], fields[6][0]);
  fixAt = millis();
  hasFix = true;
}

static void readGps() {
  while (gps.available()) {
    char c = gps.read();
    if (c == '\n' || lineLength == sizeof(line) - 1) {
      line[lineLength] = 0;
      readSentence(line);
      lineLength = 0;
    } else if (c != '\r') {
      line[lineLength++] = c;
    }
  }
}

bool position(double &latitude, double &longitude) {
  if (!hasFix || millis() - fixAt > 120000) return false;
  latitude = lastLatitude;
  longitude = lastLongitude;
  return true;
}

// ---------------------------------------------------------------- all together

void startControls() {
  pinMode(PIN_TALK, INPUT_PULLUP);
  pinMode(PIN_REPEAT, INPUT_PULLUP);
  pinMode(PIN_LED, OUTPUT);
  gps.setRxBufferSize(1024);
  gps.begin(9600, SERIAL_8N1, PIN_GPS_TO_BOARD, PIN_BOARD_TO_GPS);
  xTaskCreate(watchButtons, "buttons", 3072, nullptr, 5, nullptr);
}

void tick() {
  static uint32_t triedAt = 0;
  readGps();
  bool connected = WiFi.status() == WL_CONNECTED;
  digitalWrite(PIN_LED, connected || millis() / 300 % 2 ? HIGH : LOW);   // blinks without Wi-Fi
  if (!connected && millis() - triedAt > 10000) {
    triedAt = millis();
    WiFi.disconnect();
    WiFi.begin(WIFI_NAME, WIFI_PASSWORD);
  }
}
