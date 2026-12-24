#include "sound.h"

#include <ESP_I2S.h>

static I2SClass mic(I2S_NUM_0);   // this kind of microphone only works on the first port
static I2SClass speaker(I2S_NUM_1);
static uint32_t rateNow = MIC_RATE;

static uint8_t *buffer = nullptr;
static volatile size_t recorded = 0;
static volatile bool recordingNow = false;
static volatile bool recorderBusy = false;

int volume = 60;

static bool startMic() {
  mic.setPinsPdmRx(PIN_MIC_CLOCK, PIN_MIC_DATA);
  return mic.begin(I2S_MODE_PDM_RX, MIC_RATE, I2S_DATA_BIT_WIDTH_16BIT, I2S_SLOT_MODE_MONO);
}

void startSound() {
  buffer = (uint8_t *)ps_malloc(MAX_RECORDING);
  speaker.setPins(PIN_SPEAKER_BCLK, PIN_SPEAKER_LRC, PIN_SPEAKER_DIN);
  if (!speaker.begin(I2S_MODE_STD, MIC_RATE, I2S_DATA_BIT_WIDTH_16BIT, I2S_SLOT_MODE_MONO)) {
    Serial.println("The speaker couldn't be started");
  }
}

static void beepListening();

// ---------------------------------------------------------------- recording

static void record(void *) {
  while (recordingNow && recorded < MAX_RECORDING) {
    size_t want = min((size_t)1024, MAX_RECORDING - recorded);
    recorded = recorded + mic.readBytes((char *)buffer + recorded, want);
  }
  recorderBusy = false;
  vTaskDelete(nullptr);
}

bool startRecording() {
  recorded = 0;
  bool started = buffer != nullptr && startMic();
  beepListening();
  if (!started) {
    Serial.println("The microphone couldn't be started");
    return false;
  }
  // The microphone clicks when it starts, and hears the beep: leave out what it has kept so far.
  static char ignored[1024];
  for (int i = 0; i < 4; i++) mic.readBytes(ignored, sizeof(ignored));
  recordingNow = true;
  recorderBusy = true;
  if (xTaskCreate(record, "record", 4096, nullptr, 6, nullptr) != pdPASS) {
    recordingNow = false;
    recorderBusy = false;
    mic.end();
    return false;
  }
  return true;
}

size_t stopRecording() {
  recordingNow = false;
  while (recorderBusy) delay(1);
  mic.end();
  return recorded & ~(size_t)1;
}

const uint8_t *recording() { return buffer; }

// ---------------------------------------------------------------- playing

void speakerRate(uint32_t rate) {
  if (rate == rateNow) return;
  speaker.configureTX(rate, I2S_DATA_BIT_WIDTH_16BIT, I2S_SLOT_MODE_MONO);
  rateNow = rate;
}

void playSamples(int16_t *samples, size_t count) {
  // The amplifier has no volume control.
  for (size_t i = 0; i < count; i++) samples[i] = (int32_t)samples[i] * volume / 100;
  speaker.write((const uint8_t *)samples, count * 2);
}

void speakerSilence() {
  int16_t quiet[256] = {};
  for (int i = 0; i < 8; i++) speaker.write((const uint8_t *)quiet, sizeof(quiet));
}

/** Beeps stay loud enough to notice when the voice is turned down. */
static void beep(int frequency, int ms, int loudness = 0) {
  if (loudness == 0) loudness = max(volume, 40);
  speakerRate(MIC_RATE);
  int16_t samples[160];
  const int total = MIC_RATE / 1000 * ms;
  for (int done = 0; done < total; done += 160) {
    for (int i = 0; i < 160; i++) {
      int edge = min(done + i, total - done - i);   // fade in and out, so it doesn't click
      float fade = edge >= 80 ? 1.0f : max(edge, 0) / 80.0f;
      samples[i] = sinf(2 * PI * frequency * (done + i) / MIC_RATE) * 20000 * fade * loudness / 100;
    }
    speaker.write((const uint8_t *)samples, sizeof(samples));
  }
}

static void pause(int ms) {
  int16_t quiet[160] = {};
  for (int i = 0; i < ms / 10; i++) speaker.write((const uint8_t *)quiet, sizeof(quiet));
}

static void beepListening() { beep(1000, 80); speakerSilence(); }
void beepWaiting() { beep(500, 30, 15); speakerSilence(); }
void beepConnected() { beep(700, 100); pause(40); beep(1100, 120); speakerSilence(); }
void beepProblem() { beep(600, 150); pause(60); beep(350, 250); speakerSilence(); }
void beepRefused() {
  for (int i = 0; i < 4; i++) { beep(500, 250); pause(100); }   // not lower: a tiny speaker would hardly play it
  speakerSilence();
}
void beepCantSee() {
  for (int i = 0; i < 3; i++) { beep(900, 150); pause(100); }
  speakerSilence();
}
void beepEmergency() { beep(1500, 700); speakerSilence(); }
void beepStopped() { beep(1400, 200); pause(100); beep(1000, 200); pause(100); beep(700, 400); speakerSilence(); }
void beepAlertSent() { beep(700, 100); beep(1000, 100); beep(1400, 200); speakerSilence(); }
