# LAAS STT Backend

FastAPI-based backend for speech-to-text using `faster-whisper`.

## Directory Structure

```
backend/
├── app/                  # Application code
│   ├── main.py           # Main FastAPI app
│   ├── discovery.py      # Network discovery utilities
│   ├── logger.py         # Logging configuration
│   └── templates/        # Dashboard template
├── docker/               # Docker configuration (flattened)
│   ├── Dockerfile
│   ├── docker-compose.yml
│   ├── Makefile
│   └── DOCKER_README.md
├── media/                # Test audio files
├── tests/                # Tests (pytest)
│   └── test_main.py
├── requirements.txt
└── README.md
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
make logs     # Follow logs
make health   # Check health endpoint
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
make build
make run
```

Environment variables (optional):

- `WHISPER_MODEL` (default: `base`)
- `WHISPER_DEVICE` (default: `cpu`)
- `WHISPER_COMPUTE_TYPE` (default: `int8`)

## API

See `CURRENT_STATE.md` for the authoritative backend contract.

### Sessions

- `POST /sessions/start`
- `POST /sessions/{session_id}/finish`
- `GET /sessions/{session_id}`
- `POST /sessions/{session_id}/ping`

### Settings

- `POST /settings`

### STT Jobs (HTTP)

- `POST /stt/jobs` (multipart)
- `GET /stt/jobs/{job_id}`
- `GET /stt/jobs/{job_id}/wait`

## Testing

```bash
# Run tests inside the running Docker container
cd backend/docker
make run
docker compose -f docker-compose.yml exec main-stt python -m pytest -q
```
