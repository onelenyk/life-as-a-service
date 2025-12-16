# LAAS STT Backend — Current State

This document is the single source of truth for the current backend behavior, API contract, and local/Docker workflows.

## Overview

- **Service**: FastAPI + `faster-whisper`
- **Transport**: HTTP (no WebSocket streaming)
- **Model loading**:
  - Loads on startup in Docker
  - Also supports **lazy-load** on first transcription if needed
- **Job processing**: asynchronous queue with job IDs
- **Dashboard**: simple HTML dashboard served at `/dashboard`

## Run (Docker)

From `backend/docker`:

```bash
make build
make run
make health
make logs
```

Environment variables (via compose):

- `WHISPER_MODEL` (e.g. `small`)
- `WHISPER_DEVICE` (e.g. `cpu`)
- `WHISPER_COMPUTE_TYPE` (e.g. `int8`)
- `ADVERTISE_IP` (auto-detected in `docker/Makefile`)

## Health

### `GET /health`

Returns readiness and model status.

Response example:

```json
{
  "status": "READY",
  "details": {
    "model": "small",
    "device": "cpu",
    "compute_type": "int8"
  },
  "model_loaded": true
}
```

## Sessions

Sessions are a lightweight lifecycle object for clients (Android) to correlate requests.

### Start session

`POST /sessions/start`

Response:

```json
{ "session_id": "<uuid>", "status": "ACTIVE" }
```

### Finish session

`POST /sessions/{session_id}/finish`

Response:

```json
{ "session_id": "<uuid>", "status": "FINISHED" }
```

### Get session

`GET /sessions/{session_id}`

Response:

```json
{
  "session_id": "<uuid>",
  "status": "ACTIVE|FINISHED",
  "created_at": "<iso>",
  "finished_at": "<iso|null>"
}
```

### Ping session

`POST /sessions/{session_id}/ping`

Response:

```json
{ "pong": true, "session_id": "<uuid>" }
```

## Settings

Optional endpoint to override runtime settings; defaults are built-in.

### Update settings

`POST /settings`

Body: JSON object (merged into current settings).

Response:

```json
{ "status": "updated", "settings": { "...": "..." } }
```

## STT Jobs (asynchronous)

### Create job

`POST /stt/jobs`

Multipart form-data:

- `audio` (file, `audio/wav` recommended)
- `language` (optional, default `uk`)
- `segment_id` (required)
- `session_id` (required)
- `start_ms` (optional, default `0`)

Response:

- **HTTP 202**

```json
{
  "job_id": "<uuid>",
  "status": "PENDING",
  "message": "Job enqueued successfully"
}
```

### Job status

`GET /stt/jobs/{job_id}`

Response:

```json
{
  "job_id": "<uuid>",
  "status": "PENDING|PROCESSING|DONE|ERROR",
  "created_at": "<iso>",
  "started_at": "<iso|null>",
  "finished_at": "<iso|null>",
  "error": "<string|null>",
  "result": {
    "text": "...",
    "language": "...",
    "language_probability": 0.0
  }
}
```

### Wait for completion (long poll)

`GET /stt/jobs/{job_id}/wait?timeout_s=30`

- Returns the same payload as job status.

### Queue visibility

`GET /queue`

Returns queue length + jobs list.

## Dashboard

`GET /dashboard`

Serves an HTML dashboard (template in `app/templates/dashboard.html`).

## Testing

### Run tests inside container

From `backend/docker`:

```bash
make run
docker compose -f docker-compose.yml exec main-stt python -m pytest -q
```

Notes:
- Tests use `media/wokbalance.wav`.
- Tests use `/test/process/{job_id}` to process jobs synchronously.

## Test-only endpoint

### Process job synchronously

`POST /test/process/{job_id}`

For tests only; processes the job immediately and marks it complete.

## Repository layout

```text
backend/
  app/
    main.py
    discovery.py
    logger.py
    templates/dashboard.html
  docker/
    Dockerfile
    docker-compose.yml
    Makefile
    DOCKER_README.md
  media/
    wokbalance.wav
    ...
  tests/
    test_main.py
  requirements.txt
  README.md
```
