#include "camera.h"

#include <esp_camera.h>

#include "controls.h"

static bool running = false;
static bool isSmall = false;

/**
 * The first pictures are too dark while the camera adjusts to the light. False, and the camera off,
 * if none comes: each try blocks for seconds, which could hold up an emergency.
 */
static bool skip(int count) {
  for (int i = 0; i < count && !emergencyPending(); i++) {
    camera_fb_t *frame = esp_camera_fb_get();
    if (frame == nullptr) {
      Serial.println("The camera gives no pictures");
      esp_camera_deinit();
      running = false;
      return false;
    }
    esp_camera_fb_return(frame);
  }
  return true;
}

bool cameraOn(bool small) {
  const framesize_t size = small ? FRAMESIZE_VGA : FRAMESIZE_XGA;
  if (running) {
    if (small != isSmall) {
      sensor_t *sensor = esp_camera_sensor_get();
      sensor->set_framesize(sensor, size);
      isSmall = small;
      return skip(2);
    }
    return true;
  }
  camera_config_t config = {};
  config.ledc_channel = LEDC_CHANNEL_0;
  config.ledc_timer = LEDC_TIMER_0;
  config.pin_d0 = 15;
  config.pin_d1 = 17;
  config.pin_d2 = 18;
  config.pin_d3 = 16;
  config.pin_d4 = 14;
  config.pin_d5 = 12;
  config.pin_d6 = 11;
  config.pin_d7 = 48;
  config.pin_xclk = 10;
  config.pin_pclk = 13;
  config.pin_vsync = 38;
  config.pin_href = 47;
  config.pin_sccb_sda = 40;
  config.pin_sccb_scl = 39;
  config.pin_pwdn = -1;
  config.pin_reset = -1;
  config.xclk_freq_hz = 20000000;
  config.pixel_format = PIXFORMAT_JPEG;
  config.frame_size = FRAMESIZE_XGA;   // the biggest one used, so the buffers fit both
  config.jpeg_quality = 12;
  config.fb_count = 2;
  config.fb_location = CAMERA_FB_IN_PSRAM;
  config.grab_mode = CAMERA_GRAB_LATEST;
  esp_err_t error = esp_camera_init(&config);
  if (error != ESP_OK) {
    Serial.printf("Camera error 0x%x. Check that the camera cable is pushed in all the way.\n", error);
    return false;
  }
  running = true;
  isSmall = small;
  sensor_t *sensor = esp_camera_sensor_get();
  if (small) sensor->set_framesize(sensor, size);
  if (CAMERA_UPSIDE_DOWN) {
    sensor->set_vflip(sensor, 1);
    sensor->set_hmirror(sensor, 1);
  }
  return skip(3);
}

void cameraOff() {
  if (!running || KEEP_CAMERA_ON) return;
  esp_camera_deinit();
  running = false;
}

bool takePicture(Pictures &pictures, size_t keep) {
  if (!running) return false;
  camera_fb_t *frame = esp_camera_fb_get();
  if (frame == nullptr) return false;
  while (!pictures.empty() && pictures.size() >= keep) {
    free(pictures.front().data);
    pictures.erase(pictures.begin());
  }
  uint8_t *copy = (uint8_t *)ps_malloc(frame->len);
  if (copy != nullptr) {
    memcpy(copy, frame->buf, frame->len);
    pictures.push_back({copy, frame->len});
  }
  esp_camera_fb_return(frame);
  return copy != nullptr;
}

void drop(Pictures &pictures) {
  for (Picture &picture : pictures) free(picture.data);
  pictures.clear();
}
