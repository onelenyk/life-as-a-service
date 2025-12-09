# LAAS STT Backend

FastAPI-based backend for speech-to-text using `faster-whisper`.

## Directory Structure

```
backend/
├── app/                    # Application code
│   ├── main.py            # Main FastAPI app with Whisper
│   ├── hello_world.py     # Simple hello world endpoint
│   ├── discovery.py       # Network discovery utilities
│   ├── logger.py          # Logging configuration
│   ├── static/            # Static files
│   │   └── status.html    # Status dashboard HTML
│   └── main-enhanced.py   # Enhanced version (deprecated)
├── docker/                # Docker configuration
│   ├── docker-compose.yml        # Development setup
│   ├── docker-compose.prod.yml   # Production setup
│   ├── main/             # Docker build files
│   │   ├── docker-compose.yml
│   │   ├── Dockerfile
│   │   └── README.md
│   └── DOCKER_README.md  # Docker documentation
├── scripts/              # Test scripts
│   ├── test_http.py      # HTTP API test
│   └── test_websocket.py # WebSocket test
├── tests/                # Unit tests
│   └── test_main.py      # Basic endpoint tests
├── media/                # Test audio files
├── requirements.txt      # Full dependencies
├── requirements-minimal.txt  # Minimal dependencies
└── README.md            # This file
```

## Setup

### Local Development

```bash
cd backend
python -m venv .venv
source .venv/bin/activate  # On Windows: .venv\\Scripts\\activate
pip install -r requirements.txt
```

### Docker Development

```bash
cd backend/docker
make build    # Build Docker image
make run      # Start container
make dev      # Development with hot reload
```

## Running the server

### Local

```bash
cd backend
uvicorn app.main:app --host 0.0.0.0 --port 8000
```

### Docker

```bash
cd backend/docker
docker compose up
```

Environment variables (optional):

- `WHISPER_MODEL` (default: `base`)
- `WHISPER_DEVICE` (default: `cpu`)
- `WHISPER_COMPUTE_TYPE` (default: `int8`)

## API

### POST /stt

Multipart form-data:

- `audio`: audio file (e.g. 16-bit PCM WAV, 16 kHz mono, ~5-10s)
- `language` (optional): language code (default: `uk`)
- `segment_id` (optional): client-generated ID for the chunk
- `start_ms` (optional): start time of this chunk in ms (client-side clock)

Response JSON (success):

```json
{
  "segment_id": "string",
  "start_ms": 0,
  "language": "uk",
  "language_probability": 0.99,
  "text": "full combined transcription",
  "segments": [
    { "id": 0, "start": 0.0, "end": 4.2, "text": "..." }
  ]
}
```

### WebSocket /ws/stt

Real-time speech-to-text via WebSocket with streaming audio chunks.

#### Protocol Overview

**Message Types & Naming Conventions**:
- **StartSession**: Initialize transcription session
- **AudioData**: Stream audio chunks with audio_id
- **PartialResult**: Real-time transcription updates
- **FinalResult**: Complete transcription at session end
- **Error**: Error notifications
- **EndSession**: Terminate session

**Identifier Types**:
- **session_id**: WebSocket session-level identifier (persistent across session)
- **audio_id**: Individual audio chunk identifier (UUID for each audio segment)

#### Complete Message Flow

```
Client                          Server
   |                               |
   | 1. WebSocket Connect          |
   |------------------------------>|
   |                               |
   | 2. StartSession (JSON)        |
   |------------------------------>|
   |                               |
   | 3. SessionStarted (JSON)      |
   |<------------------------------|
   |                               |
   | 4. AudioData (Binary)         |
   |------------------------------>|
   |                               |
   | 5. PartialResult (JSON)       |
   |<------------------------------|
   |     ... (more audio chunks)   |
   |                               |
   | 6. EndSession (Binary)        |
   |------------------------------>|
   |                               |
   | 7. FinalResult (JSON)         |
   |<------------------------------|
   |                               |
   | 8. WebSocket Close            |
   |<------------------------------|
```

#### Message Format

**1. StartSession: Initial Metadata (JSON Text Message)**

**Purpose**: Initialize a new transcription session

**Request**:
```json
{
  "language": "uk",
  "session_id": "optional-custom-session-id"
}
```

**Required Fields**:
- `language`: Language code (e.g., `"uk"`, `"en"`, `"auto"` for auto-detection)

**Optional Fields**:
- `session_id`: Custom session identifier (string, max 64 chars). If omitted, server generates UUID.

**Response - Success**:
```json
{
  "type": "session_started",
  "session_id": "confirmed-session-id"
}
```

**Response - Error**:
```json
{
  "type": "error",
  "session_id": "session-id-or-empty",
  "error": "descriptive error message"
}
```

**2. AudioData: Audio Streaming (Binary Messages)**

**Purpose**: Stream audio chunks for real-time transcription

**Format**: `[16 bytes audio_id header] + [16-bit PCM audio data]`

**Components**:
- **audio_id Header**: 16 bytes containing a UUID (most significant 8 bytes first, then least significant 8 bytes)
- **Audio Data**: Raw 16-bit PCM audio samples

**Special audio_id**: All zeros (`00000000-0000-0000-0000-000000000000`) signals end of session.

**Audio Requirements**:
- **Sample Rate**: 16000 Hz
- **Channels**: 1 (mono)
- **Bit Depth**: 16-bit signed integer
- **Format**: Raw PCM (no WAV headers)

**3. Server → Client: Transcription Results**

**PartialResult (during streaming)**:
```json
{
  "type": "partial_result",
  "session_id": "session-id",
  "audio_id": "chunk-uuid",
  "text": "partial transcription text",
  "processing_time_ms": 150
}
```

**FinalResult (at session end)**:
```json
{
  "type": "final_result",
  "session_id": "session-id",
  "audio_id": "chunk-uuid",
  "text": "complete transcription text"
}
```

**Error (any phase)**:
```json
{
  "type": "error",
  "session_id": "session-id",
  "audio_id": "optional-audio-id",
  "error": "descriptive error message"
}
```

#### Session Termination

**EndSession: Client → Server (Binary Message)**

**Purpose**: Signal end of transcription session

**Format**: Binary message with audio_id header set to all zeros
```
audio_id: 00000000-0000-0000-0000-000000000000
Audio data: empty (0 bytes)
```

**Response**: Server sends FinalResult and closes WebSocket connection.

#### Audio Requirements
- **Format**: 16-bit PCM, 16kHz, mono
- **Chunking**: Send audio in chunks as it's recorded
- **Real-time**: Server processes audio incrementally for low-latency responses

## Testing

```bash
# Unit tests
cd backend
source venv/bin/activate  # Activate virtual environment
python -m pytest tests/ -v

# HTTP API test
python scripts/test_http.py

# WebSocket test
python scripts/test_websocket.py
```
