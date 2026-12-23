// The camera, and short bursts of pictures kept in PSRAM.
#pragma once

#include <vector>

#include "settings.h"

struct Picture {
  uint8_t *data;
  size_t size;
};
typedef std::vector<Picture> Pictures;

/** Small pictures are quicker to send, for walking mode. False if the camera doesn't answer. */
bool cameraOn(bool small = false);
void cameraOff();
/** Adds a picture taken now, and drops the oldest ones over the limit. */
bool takePicture(Pictures &pictures, size_t keep);
void drop(Pictures &pictures);
