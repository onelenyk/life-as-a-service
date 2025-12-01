# LAAS STT Backend

FastAPI-based backend for speech-to-text using `faster-whisper`.

## Directory Structure

```
backend/
├── app/                    # Application code
│   ├── main.py            # Main FastAPI app with Whisper
│   └── main-minimal.py    # Minimal version without Whisper
├── docker/                # Docker configuration
│   ├── Dockerfile         # Full build with Whisper
│   ├── Dockerfile.simple  # Minimal build (mock transcription)
│   ├── .dockerignore      # Docker ignore file
│   ├── docker-compose.yml        # Development setup
│   ├── docker-compose.prod.yml   # Production setup
│   ├── Makefile          # Docker management commands
│   └── DOCKER_README.md  # Docker documentation
├── scripts/              # Test scripts
│   ├── test_http.py      # HTTP API test
│   └── test_websocket.py # WebSocket test
├── tests/                # Unit tests (empty)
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

Real-time speech-to-text via WebSocket.

## Testing

```bash
# HTTP API test
cd backend
python scripts/test_http.py

# WebSocket test
python scripts/test_websocket.py
```
