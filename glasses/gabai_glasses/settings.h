// Pins, times and sizes. The Wi-Fi, server and glasses code are in config.h.
#pragma once

#include <Arduino.h>

#if __has_include("config.h")
#include "config.h"
#else
#error "Copy config.example.h, name the copy config.h, and fill in the Wi-Fi, server and glasses code"
#endif

// ---- pins (Seeed XIAO ESP32-S3 Sense), the same as the wiring table in HARDWARE.md
const int PIN_BATTERY = 1;        // D0, through two 220k resistors
const int PIN_TALK = 2;           // D1
const int PIN_REPEAT = 9;         // D10, hold for an emergency
const int PIN_LED = 7;            // D8
const int PIN_SPEAKER_BCLK = 4;   // D3
const int PIN_SPEAKER_LRC = 5;    // D4
const int PIN_SPEAKER_DIN = 6;    // D5
const int PIN_GPS_TO_BOARD = 44;  // D7, the GPS's TX
const int PIN_BOARD_TO_GPS = 43;  // D6, the GPS's RX
const int PIN_MIC_CLOCK = 42;     // inside the board
const int PIN_MIC_DATA = 41;      // inside the board

// ---- sound
const int MIC_RATE = 16000;
const size_t MAX_RECORDING = MIC_RATE * 2 * 60;   // one minute

// ---- pictures
const int BURST = 8;                   // pictures kept from before an emergency, and taken after it
const uint32_t PICTURE_EVERY_MS = 200;

// ---- times
const uint32_t EMERGENCY_HOLD_MS = 3000;
const uint32_t STATUS_EVERY_MS = 60000;
const uint32_t ANSWER_TIMEOUT_MS = 60000;
const uint32_t LOOK_TIMEOUT_MS = 10000;
const uint32_t ALERT_TIMEOUT_MS = 10000;
const uint32_t WIFI_START_MS = 15000;         // after switching on: how long to wait before saying there is no server
const uint32_t STOP_HOLD_MS = 3000;           // the talk button ends an emergency that the server refuses
const uint32_t REFUSED_BEEP_EVERY_MS = 30000; // the server doesn't accept these glasses: remind this often
const uint32_t BLIND_BEEP_EVERY_MS = 30000;   // walking mode can't see: remind this often
