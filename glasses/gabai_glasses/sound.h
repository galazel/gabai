// The microphone and the speaker.
#pragma once

#include "settings.h"

void startSound();

/** Beeps, then records in the background until stopRecording(), or until a minute is full. */
bool startRecording();
/** Returns how many bytes were recorded: 16-bit, mono, 16 kHz. */
size_t stopRecording();
const uint8_t *recording();

extern int volume;   // 0-100, set by the server

/** Tells the speaker how fast the next samples are. */
void speakerRate(uint32_t rate);
/** Plays 16-bit mono samples at the current volume. Changes them in place. */
void playSamples(int16_t *samples, size_t count);
void speakerSilence();

// One short beep, from startRecording(), means: speak now. These are the others, because the wearer can't see the light.
void beepWaiting();        // a soft tick: still thinking
void beepConnected();      // two going up: connected
void beepProblem();        // two going down: the server can't be reached, or has a problem
void beepRefused();        // four low: the server doesn't accept these glasses, so nobody can be alerted
void beepCantSee();        // three: walking mode isn't watching
void beepEmergency();      // one long: the emergency was noticed, sending it
void beepStopped();        // three going down: the emergency was stopped, nobody was alerted
void beepAlertSent();      // three going up: the guardian has it
