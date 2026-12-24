// Copy this file, name the copy config.h, and fill it in. config.h is never uploaded to GitHub.
#pragma once

// The same Wi-Fi as the laptop and the phone. It must be 2.4 GHz.
#define WIFI_NAME "your-wifi-name"
#define WIFI_PASSWORD "your-wifi-password"

// The laptop that runs the server (the AI folder). Find its address with ipconfig.
#define SERVER_ADDRESS "192.168.1.7"
#define SERVER_PORT 8000

// The code on the QR label, paired in the app.
#define GLASSES_CODE "GABAI-SAMPLE1"

// The same as DEVICE_API_KEY in the server's AI/.env. Leave it empty if that isn't set.
// If they differ, the server refuses everything, also emergencies: four low beeps.
#define DEVICE_KEY ""

// Set to true if the pictures come out upside down.
#define CAMERA_UPSIDE_DOWN false

// Set to true only if the camera works once and then fails. It drains the battery faster.
#define KEEP_CAMERA_ON false
