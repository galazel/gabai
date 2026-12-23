// The buttons, light, battery and GPS.
#pragma once

#include "settings.h"

enum Button { TALK, REPEAT };

void startControls();
/** Reads the GPS, runs the light and reconnects the Wi-Fi. Call it in every loop that waits. */
void tick();

bool isDown(Button button);
/** The repeat button was pressed and let go before it became an emergency. True once per press. */
bool takeRepeatTap();
/** The repeat button has been held for 3 seconds. Stays true until takeEmergency(). */
bool emergencyPending();
bool takeEmergency();
/** A button wants something: stop talking or waiting. */
bool interrupted();

/** 0-100, or -1 when the resistors aren't connected. */
int batteryLevel();
int batteryMillivolts();
/** False without a GPS fix from the last two minutes. */
bool position(double &latitude, double &longitude);
