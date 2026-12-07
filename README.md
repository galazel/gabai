
# GABAI - AI-Powered Assistive Smart Glasses

**GABAI** is an artificial intelligence and computer vision-based assistive smart glasses system designed to improve the independence, safety, and mobility of individuals who are blind or visually impaired.

The system uses a camera to capture the user's surroundings, an AI-powered camera system to detect and identify selected objects and physical obstacles, a microphone for voice-based interaction, and integrated speakers to provide audio descriptions, responses, and alerts.

GABAI also features a charging case with USB charging as its primary charging method and a solar-powered backup feature to provide supplementary power when sunlight is available.

## Project Objectives

The project aims to:

1. Enable voice-based interaction between the user and the AI assistant using an integrated microphone.
2. Detect and identify physical obstacles that may block or interfere with the user's path, such as people, walls, furniture, doors, poles, and other objects, using an AI-powered camera system.
3. Provide audio-based descriptions and responses through the integrated speakers based on information captured by the camera.
4. Integrate a charging system using a separate USB charging port and solar-powered backup feature in the charging case.

## Proposed Design
<img width="2048" height="1448" alt="image" src="https://github.com/user-attachments/assets/15e42e99-30ff-4932-9549-1488c761ca2a" />
<img width="2048" height="1448" alt="image" src="https://github.com/user-attachments/assets/a01bb7b0-03ae-4d42-9606-4bb7d1553b34" />

## Key Features

### 1. AI-Powered Object and Obstacle Detection

- Captures images of the user's surroundings through the integrated camera.
- Uses an AI-powered computer vision system to detect and identify selected objects and obstacles.
- Supports recognition of objects such as people, walls, furniture, doors, and poles.

### 2. Voice-Based Interaction

- Captures spoken commands and questions through the integrated MEMS microphone.
- Allows users to communicate with the AI assistant through voice.
- Processes supported voice commands and questions.

### 3. Audio Descriptions and Feedback

- Provides spoken descriptions based on information captured and processed by the camera.
- Delivers audio responses and alerts through the integrated speakers.
- Allows users to receive environmental information without relying on a visual display.

### 4. USB Charging

- Uses a separate USB charging port for regular charging.
- Supports charging through a USB cable and suitable power adapter.

### 5. Solar-Powered Backup

- Uses a solar panel integrated into the charging case.
- Provides supplementary electrical power when sunlight is available.
- Uses a solar regulator to control solar-generated power.

## Hardware Components

| Component | Function |
|---|---|
| ESP32-S3 Development Board | Controls the smart glasses components and manages communication between the sensors and main processing system. |
| OV2640 Camera Module | Captures images and video of the user's surroundings for object and obstacle detection. |
| MEMS Microphone Module | Captures the user's voice for voice commands and interaction with the AI assistant. |
| Mini Speakers (8Ω, 1W) | Provides audio descriptions, alerts, and AI-generated responses. |
| 3.7V Li-Po Battery | Supplies portable power to the electronic components of the smart glasses. |
| 5V Solar Panel | Converts sunlight into electrical energy as a backup charging source. |
| 5V 2A Single USB Solar Regulator | Regulates solar-generated power to provide a controlled output for charging. |
| Pogo-Pin Charging Modules | Provides a contact-based connection between the charging case and smart glasses for power transfer. |
| LED Indicator | Indicates the operating or charging status of the system. |
| Hook-up Wires and Connectors | Connects the electronic components and provides electrical connections. |
| Foldable Hard Sunglasses Case | Serves as the protective charging case and houses the charging components. |
| 3D-Printed Eyeglasses Frame | Holds and supports the camera, microphone, speakers, and other electronic components. |

## System Workflow

1. **Voice Input** - The user gives a spoken command or asks a question through the integrated microphone.
2. **Voice Processing** - The system receives and processes the user's voice input.
3. **Camera Processing** - When environmental information is requested, the camera captures the user's surroundings.
4. **Object and Obstacle Detection** - The AI-powered camera system processes the captured images to identify selected objects and obstacles.
5. **Audio Response** - The integrated speakers provide the corresponding description, response, or alert.
6. **Continuous Interaction** - The user can continue communicating with the AI assistant through supported voice commands and questions.

## Charging System

GABAI incorporates two charging methods:

| Charging Method | Description |
|---|---|
| USB Charging | The primary charging method. Uses a USB cable and suitable power adapter. |
| Solar-Powered Backup | A supplementary charging source integrated into the charging case that uses solar energy when sunlight is available. |

The solar-powered feature is intended to supplement the regular USB charging method.

## Intended Beneficiaries

- **Blind and Visually Impaired Individuals** - May benefit from obstacle detection, audio descriptions, and voice-based interaction.
- **Elderly Individuals** - May benefit from environmental awareness and audio feedback when experiencing vision difficulties.
- **Healthcare and Rehabilitation Centers** - May consider GABAI as a supplementary assistive device.
- **Future Researchers** - May use the study as a reference for developing and improving assistive technologies.

## Project Scope and Limitations

GABAI focuses on voice interaction, selected object and obstacle detection, audio feedback, USB charging, and solar-powered backup.

The prototype is limited to selected objects, obstacles, supported voice commands, and programmed functions incorporated into the system.

The study does not include:

- Complete autonomous navigation
- GPS tracking
- Facial recognition or emotion recognition
- Medical diagnosis
- Emergency messaging
- Advanced functions beyond the prototype's design

USB charging remains the primary charging method, while solar power serves only as a supplementary source.

The study focuses on the technical functionality and performance of the prototype through controlled experimental trials conducted by the researchers. It does not involve human respondents.

## Testing and Evaluation

The prototype will be evaluated through experimental testing of its main functions:

1. Voice-based interaction
2. AI-powered obstacle detection
3. Audio feedback
4. USB charging and solar-powered backup system

Testing will be conducted to determine whether the developed prototype performs according to its intended functions.

## Safety and Privacy

- The prototype should be tested in controlled environments.
- Electrical components, batteries, wiring, and charging circuits must be properly insulated and handled.
- Camera and microphone functions should be used only for their intended testing purposes.
- Personal information and recordings must be handled with appropriate confidentiality.
- GABAI should not replace established mobility aids, orientation and mobility training, or professional assistance.

## Project Information

| Information | Details |
|---|---|
| Project Name | GABAI |
| Project Type | AI and Computer Vision-Based Assistive Smart Glasses |
| Primary Users | Blind and Visually Impaired Individuals |
| Institution | University of Cebu Lapu-Lapu and Mandaue |
| Research Context | 3I - Work Immersion, STEM |

## Contributors

- Paulo G. Delgado
- Erika S. Dominguez
- Jake M. Galagar
- Thea Eugenia A. Gacad

**Research Adviser:** Mr. Marvin De La Cruz, LPT, MAEd-ST

---

*GABAI aims to improve environmental awareness and accessibility through artificial intelligence, computer vision, voice interaction, and audio feedback.*
