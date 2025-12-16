# Life-as-a-Service (LAAS)

LAAS is a Kotlin Multiplatform (Android-first) app with a companion Python backend for speech-to-text (STT).

## Overview

- Android client built with Compose / Kotlin Multiplatform.
- Backend service provides STT over HTTP (and related session/health endpoints).

## Repository layout

```
.
├── composeApp/   # Android app (Compose)
└── backend/      # FastAPI STT backend (Python)
```

## Tech stack

### Android

- Kotlin Multiplatform
- Jetpack Compose / Material 3
- Koin (DI)
- Ktor (networking)

### Backend

- Python
- FastAPI
- `faster-whisper` (Whisper inference)
- Docker / docker-compose (for containerized runs)

## Speech-to-text approach (what we tried)

We iterated across several STT approaches on Android:

- Built-in Android speech recognizer
- Vosk on-device
- Whisper on Android

The current direction is to offload transcription to the backend using **Python Whisper** (`faster-whisper`) for consistency and model flexibility.

## Getting started

### Android app

Open the project in Android Studio and run the `composeApp` configuration.

### Backend

See `backend/README.md` for the authoritative setup/run instructions.

## Documentation

- `backend/CURRENT_STATE.md` contains the authoritative backend contract.