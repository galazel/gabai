#include "gabai_api.h"

#include <WiFi.h>

#include "controls.h"
#include "sound.h"

bool walkingMode = false;
uint32_t lookEveryMs = 3000;
uint32_t checkEveryMs = 5000;

static const char *DEVICES = "/api/devices/" GLASSES_CODE;
static const char *ASSISTANT = "/api/ai_conversations/" GLASSES_CODE;
static const char *BOUNDARY = "gabai-7d1f0c";

struct Piece {
  const uint8_t *data;
  size_t size;
};

struct Request {
  const char *method;
  String path;
  String type;                  // of the body; empty without one
  std::vector<Piece> body;
  uint32_t timeoutMs = 15000;
  bool canStop = true;          // a button ends it
  bool ticks = false;           // tick softly while waiting, so the wearer knows it is working
};

// ---------------------------------------------------------------- reading

/** Waits for the next bytes. 0 when there are some, otherwise NO_ANSWER or STOPPED. */
static int waitForData(WiFiClient &client, const Request &request, uint32_t startedAt) {
  uint32_t tickedAt = millis();
  while (!client.available()) {
    if (request.canStop && interrupted()) return STOPPED;
    if (!client.connected() || millis() - startedAt > request.timeoutMs) return NO_ANSWER;
    if (request.ticks && millis() - tickedAt > 2500) {
      beepWaiting();
      tickedAt = millis();
    }
    tick();
    delay(2);
  }
  return 0;
}

static int readLine(WiFiClient &client, const Request &request, uint32_t startedAt, String &line) {
  line = "";
  for (;;) {
    int problem = waitForData(client, request, startedAt);
    if (problem) return problem;
    char c = client.read();
    if (c == '\n') return 0;
    if (c != '\r' && line.length() < 600) line += c;
  }
}

static int readExactly(WiFiClient &client, const Request &request, uint8_t *into, size_t size) {
  uint32_t lastData = millis();
  while (size > 0) {
    int problem = waitForData(client, request, lastData);
    if (problem) return problem;
    int got = client.read(into, size);
    if (got <= 0) continue;
    into += got;
    size -= got;
    lastData = millis();
  }
  return 0;
}

static uint32_t number(const uint8_t *bytes, int count) {
  uint32_t value = 0;
  while (count--) value = value << 8 | bytes[count];
  return value;
}

/** Plays a WAV while it arrives. */
static int playWav(WiFiClient &client, Request request, long left) {
  request.timeoutMs = 10000;   // from here on: without any new data
  request.ticks = false;
  uint8_t head[12];
  if (left < 12) return NO_ANSWER;
  int problem = readExactly(client, request, head, 12);
  if (problem) return problem;
  left -= 12;
  if (memcmp(head, "RIFF", 4) != 0 || memcmp(head + 8, "WAVE", 4) != 0) return NO_ANSWER;

  static int16_t samples[512];
  int channels = 1;
  uint32_t rate = 24000;
  for (;;) {   // the parts before the sound
    if (left < 8) return NO_ANSWER;
    if ((problem = readExactly(client, request, head, 8))) return problem;
    left -= 8;
    uint32_t size = number(head + 4, 4);
    if (memcmp(head, "data", 4) == 0) {
      left = min((uint32_t)left, size);
      break;
    }
    size += size & 1;
    if (size > (uint32_t)left) return NO_ANSWER;
    left -= size;
    bool isFormat = memcmp(head, "fmt ", 4) == 0;
    while (size > 0) {
      size_t part = min(size, (uint32_t)sizeof(samples));
      if ((problem = readExactly(client, request, (uint8_t *)samples, part))) return problem;
      if (isFormat && part >= 16) {
        const uint8_t *format = (const uint8_t *)samples;
        channels = number(format + 2, 2);
        rate = number(format + 4, 4);
        if (number(format + 14, 2) != 16 || channels < 1 || channels > 2 || rate < 8000 || rate > 48000) return NO_ANSWER;
      }
      isFormat = false;
      size -= part;
    }
  }

  speakerRate(rate);
  while (left >= 2 * channels) {
    if (request.canStop && interrupted()) {   // the rest usually arrived already, so check here too
      problem = STOPPED;
      break;
    }
    size_t part = min(left, (long)sizeof(samples)) / (2 * channels) * (2 * channels);
    if ((problem = readExactly(client, request, (uint8_t *)samples, part))) break;
    left -= part;
    size_t count = part / 2;
    if (channels == 2) {
      count /= 2;
      for (size_t i = 0; i < count; i++) samples[i] = samples[2 * i];
    }
    playSamples(samples, count);
  }
  speakerSilence();
  return problem;
}

// ---------------------------------------------------------------- asking

static int send(const Request &request, String *answer = nullptr) {
  if (WiFi.status() != WL_CONNECTED) return NO_ANSWER;
  WiFiClient client;
  if (!client.connect(SERVER_ADDRESS, SERVER_PORT, 4000)) return NO_ANSWER;
  client.setNoDelay(true);
  size_t total = 0;
  for (const Piece &piece : request.body) total += piece.size;

  String head = String(request.method) + " " + request.path + " HTTP/1.1\r\nHost: " SERVER_ADDRESS "\r\nConnection: close\r\n";
  if (DEVICE_KEY[0]) head += "X-Device-Key: " DEVICE_KEY "\r\n";
  if (request.type.length()) head += "Content-Type: " + request.type + "\r\n";
  head += "Content-Length: " + String((unsigned long)total) + "\r\n\r\n";
  if (client.write((const uint8_t *)head.c_str(), head.length()) != head.length()) return NO_ANSWER;

  for (const Piece &piece : request.body) {
    for (size_t sent = 0; sent < piece.size;) {
      if (request.canStop && interrupted()) return STOPPED;
      size_t wrote = client.write(piece.data + sent, min(piece.size - sent, (size_t)4096));
      if (wrote == 0) return NO_ANSWER;
      sent += wrote;
      tick();
    }
  }

  const uint32_t startedAt = millis();
  String line;
  int problem = readLine(client, request, startedAt, line);
  if (problem) return problem;
  int space = line.indexOf(' ');
  int status = space < 0 ? 0 : line.substring(space + 1).toInt();
  if (status < 100) return NO_ANSWER;
  long length = 0;
  bool isWav = false;
  for (;;) {
    if ((problem = readLine(client, request, startedAt, line))) return problem;
    if (line.length() == 0) break;
    int colon = line.indexOf(':');
    if (colon < 0) continue;
    String name = line.substring(0, colon), value = line.substring(colon + 1);
    name.toLowerCase();
    value.trim();
    if (name == "content-length") length = value.toInt();
    else if (name == "content-type") isWav = value.startsWith("audio/wav");
    else if (name == "x-volume") volume = constrain((int)value.toInt(), 0, 100);
    else if (name == "x-walking") walkingMode = value == "1";
    else if (name == "x-look-seconds") lookEveryMs = max(1L, (long)value.toInt()) * 1000;
    else if (name == "x-check-seconds") checkEveryMs = max(1L, (long)value.toInt()) * 1000;
    else if (name == "x-error") Serial.println("The server says: " + value);
  }

  if (status == 200 && isWav) {
    problem = playWav(client, request, length);
    return problem ? problem : status;
  }
  String text;
  length = min(length, 2000L);
  for (long i = 0; i < length; i++) {
    if ((problem = waitForData(client, request, startedAt))) return problem;
    text += (char)client.read();
  }
  if (status >= 400) Serial.printf("%s %s: %d %s\n", request.method, request.path.c_str(), status, text.c_str());
  if (answer != nullptr) *answer = text;
  return status;
}

/** Puts files and values together the way a web form sends them. */
class Form {
 public:
  void file(const char *name, const char *fileName, const char *type, const uint8_t *data, size_t size) {
    add(String("Content-Disposition: form-data; name=\"") + name + "\"; filename=\"" + fileName + "\"\r\nContent-Type: " + type);
    parts.push_back({data, size});
  }
  void value(const char *name, const String &text) {
    add(String("Content-Disposition: form-data; name=\"") + name + "\"\r\n\r\n" + text, false);
  }
  void putInto(Request &request) {
    texts.push_back(String(parts.empty() ? "--" : "\r\n--") + BOUNDARY + "--\r\n");
    parts.push_back({nullptr, 0});
    request.type = String("multipart/form-data; boundary=") + BOUNDARY;
    size_t next = 0;
    for (Piece &part : parts) {   // now that no text moves any more
      if (part.data == nullptr) part = {(const uint8_t *)texts[next].c_str(), texts[next].length()}, next++;
    }
    request.body = parts;
  }

 private:
  void add(const String &head, bool blankLine = true) {
    texts.push_back(String(parts.empty() ? "--" : "\r\n--") + BOUNDARY + "\r\n" + head + (blankLine ? "\r\n\r\n" : ""));
    parts.push_back({nullptr, 0});
  }
  std::vector<String> texts;
  std::vector<Piece> parts;
};

static void addPosition(Form &form) {
  double latitude, longitude;
  if (position(latitude, longitude)) {
    form.value("latitude", String(latitude, 6));
    form.value("longitude", String(longitude, 6));
  }
}

static String positionJson() {
  double latitude, longitude;
  if (!position(latitude, longitude)) return "";
  return ", \"latitude\": " + String(latitude, 6) + ", \"longitude\": " + String(longitude, 6);
}

/** The number after "name": in a small JSON answer. */
static long jsonNumber(const String &json, const char *name, long otherwise) {
  int at = json.indexOf(String("\"") + name + "\":");
  if (at < 0) return otherwise;
  String rest = json.substring(at + strlen(name) + 3);
  rest.trim();
  if (rest.startsWith("true")) return 1;
  if (rest.startsWith("false")) return 0;
  return rest.toInt();
}

static int sendJson(const String &path, const String &json, String *answer, uint32_t timeoutMs, bool canStop) {
  Request request;
  request.method = "POST";
  request.path = path;
  request.type = "application/json";
  request.body = {{(const uint8_t *)json.c_str(), json.length()}};
  request.timeoutMs = timeoutMs;
  request.canStop = canStop;
  return send(request, answer);
}

static int get(const String &path) {
  Request request;
  request.method = "GET";
  request.path = path;
  return send(request);
}

// ---------------------------------------------------------------- what the glasses can ask

int askAssistant(const uint8_t *audio, size_t audioSize, const Pictures &pictures) {
  Form form;
  if (audioSize > 0) form.file("audio", "said.pcm", "application/octet-stream", audio, audioSize);
  // The server looks at the sharpest one. If the wearer asks for help, they all become the live photo.
  for (const Picture &picture : pictures) form.file("frames", "p.jpg", "image/jpeg", picture.data, picture.size);
  addPosition(form);
  int battery = batteryLevel();
  if (battery >= 0) form.value("battery_level", String(battery));
  Request request;
  request.method = "POST";
  request.path = String(ASSISTANT) + "/voice";
  request.timeoutMs = ANSWER_TIMEOUT_MS;
  request.ticks = true;
  form.putInto(request);
  return send(request);
}

int checkAnnouncement() { return get(String(ASSISTANT) + "/announcement"); }

int sayAgain() { return get(String(ASSISTANT) + "/repeat"); }

int look(const Picture &picture) {
  Form form;
  form.file("image", "p.jpg", "image/jpeg", picture.data, picture.size);
  Request request;
  request.method = "POST";
  request.path = String(ASSISTANT) + "/look";
  request.timeoutMs = LOOK_TIMEOUT_MS;
  form.putInto(request);
  return send(request);
}

int sendStatus() {
  String json = "{\"status\": \"online\"" + positionJson();
  int battery = batteryLevel();
  if (battery >= 0) json += ", \"battery_level\": " + String(battery);
  String answer;
  int status = sendJson(String(DEVICES) + "/status", json + "}", &answer, 10000, true);
  if (status == 200) {
    volume = constrain((int)jsonNumber(answer, "volume", volume), 0, 100);
    walkingMode = jsonNumber(answer, "walking", 0) == 1;
    lookEveryMs = max(1L, jsonNumber(answer, "look_seconds", 3)) * 1000;
  }
  return status;
}

int sendAlert(int &alertId) {
  String answer;
  String json = "{\"title\": \"Emergency button pressed\"" + positionJson() + "}";
  int status = sendJson(String(DEVICES) + "/alerts", json, &answer, ALERT_TIMEOUT_MS, false);
  if (status == 201) alertId = jsonNumber(answer, "alert_id", -1);
  return status;
}

int sendLivePhoto(int alertId, const Pictures &pictures, uint32_t frameMs) {
  Form form;
  for (const Picture &picture : pictures) form.file("frames", "p.jpg", "image/jpeg", picture.data, picture.size);
  form.value("frame_ms", String((unsigned long)constrain(frameMs, (uint32_t)50, (uint32_t)1000)));
  Request request;
  request.method = "POST";
  request.path = String(DEVICES) + "/alerts/" + String(alertId) + "/live-photo";
  request.timeoutMs = 30000;
  request.canStop = false;
  form.putInto(request);
  return send(request);
}

int speak(const char *text, bool canStop) {
  return sendJson(String(ASSISTANT) + "/speak", String("{\"text\": \"") + text + "\"}", nullptr, 30000, canStop);
}

int whatWasHeard(const uint8_t *audio, size_t audioSize, String &answer) {
  Form form;
  form.file("audio", "said.pcm", "application/octet-stream", audio, audioSize);
  Request request;
  request.method = "POST";
  request.path = String(ASSISTANT) + "/listen";
  request.timeoutMs = 30000;
  form.putInto(request);
  return send(request, &answer);
}
