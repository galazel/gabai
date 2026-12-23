// Talking to the Gabai server.
#pragma once

#include "camera.h"
#include "settings.h"

// request() and the functions below return the server's status, or one of these.
const int NO_ANSWER = -1;
const int STOPPED = -2;   // a button was pressed

extern bool walkingMode;          // set by every answer
extern uint32_t lookEveryMs;
extern uint32_t checkEveryMs;

/** A question: what was recorded, and the pictures taken meanwhile. The answer is played. */
int askAssistant(const uint8_t *audio, size_t audioSize, const Pictures &pictures);
/** Anything to say by itself? If so, it is played. */
int checkAnnouncement();
int sayAgain();
/** Walking mode: one picture. A warning is played at once. */
int look(const Picture &picture);
int sendStatus();
/** Sets alertId on 201. Buttons don't stop it. */
int sendAlert(int &alertId);
int sendLivePhoto(int alertId, const Pictures &pictures, uint32_t frameMs);
/** Says a sentence with the server's voice. */
int speak(const char *text, bool canStop = true);
/** Microphone test: what the server understood. */
int whatWasHeard(const uint8_t *audio, size_t audioSize, String &answer);
