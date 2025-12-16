# Full STT Backend Deployment Guide

Complete guide to build and deploy the production-ready Speech-to-Text backend with Whisper model.

## Overview

Production-ready FastAPI application providing real speech-to-text functionality using OpenAI's Whisper model.

**Features:**
- Real-time speech-to-text transcription
- HTTP and WebSocket endpoints
- Multiple Whisper model support
- Language auto-detection
- Production-ready Docker deployment
- Health monitoring and logging

## Prerequisites

### System Requirements
- Python 3.9+
- Docker Desktop (recommended for production)
- FFmpeg libraries for audio processing
- Minimum 4GB RAM (for Whisper models)

### Hardware Requirements
- **CPU**: 2+ cores recommended
- **RAM**: 4GB+ (8GB for larger models)
- **Storage**: 2GB+ for models and temp files

## Quick Start

### Option 1: Local Development (Testing)
```bash
cd backend
python3 -m pip install -r requirements.txt
python3 -m uvicorn app.main:app --host 0.0.0.0 --port 8000
```

### Option 2: Docker Production (Recommended)
```bash
cd backend/docker
make simple  # Start with mock version first
# Then upgrade to full when dependencies work
```

## Local Development Setup

### Step 1: Install Dependencies
```bash
cd backend
python3 -m venv .venv
source .venv/bin/activate  # Windows: .venv\Scripts\activate
pip install --upgrade pip
pip install -r requirements.txt
```

### Step 2: Configure Environment
```bash
# Optional: Set model preferences
export WHISPER_MODEL=base          # Options: tiny, base, small, medium, large
export WHISPER_DEVICE=cpu          # Options: cpu, cuda
export WHISPER_COMPUTE_TYPE=int8   # Options: int8, float16, float32
```

### Step 3: Run the Application
```bash
uvicorn app.main:app --host 0.0.0.0 --port 8000 --reload
```

### Step 4: Test the Endpoints
```bash
# Health check
curl http://localhost:8000/health

# Test with audio file
curl -X POST http://localhost:8000/stt \
  -F "audio=@media/test_hello.wav" \
  -F "language=en" \
  -F "segment_id=test1" \
  -F "start_ms=0"
```

## Docker Production Setup

### Current Status: Use Simple Backend First
Due to FFmpeg dependency issues, start with the mock version:

```bash
cd backend/docker
make simple
```

### Full Docker Setup (When Dependencies Fixed)
```bash
cd backend/docker/full
docker build -f Dockerfile -t laas-stt-full .
docker run -p 8000:8000 -e WHISPER_MODEL=small laas-stt-full
```

## Application Architecture

### Code Structure
```
backend/app/main.py
├── FastAPI app setup
├── CORS middleware
├── Whisper model loading (startup)
├── Health check endpoint
├── HTTP STT endpoint
└── WebSocket STT endpoint
```

### Key Components

#### Model Loading
```python
@app.on_event("startup")
async def load_model():
    global model
    model = WhisperModel(
        MODEL_SIZE,           # Model size from env
        device=MODEL_DEVICE, # CPU/GPU
        compute_type=MODEL_COMPUTE_TYPE  # Precision
    )
```

#### HTTP Endpoint
```python
@app.post("/stt")
async def transcribe(
    audio: UploadFile = File(...),
    language: str = Form(None),
    segment_id: str = Form(""),
    start_ms: int = Form(0),
):
```

#### WebSocket Endpoint
```python
@app.websocket("/ws/stt")
async def websocket_stt(websocket: WebSocket):
```

## API Endpoints

### 1. Health Check
```
GET http://localhost:8000/health
Response: {"status": "ok", "model": "base"}
```

### 2. HTTP Speech-to-Text
```
POST http://localhost:8000/stt
Content-Type: multipart/form-data

Parameters:
- audio: Audio file (WAV, MP3, etc.)
- language: Language code (optional, auto-detect if None)
- segment_id: Client-generated ID
- start_ms: Start time in milliseconds

Response:
{
  "segment_id": "string",
  "start_ms": 0,
  "language": "en",
  "language_probability": 0.99,
  "text": "transcribed text",
  "segments": [
    {"id": 0, "start": 0.0, "end": 2.5, "text": "segment text"}
  ]
}
```

### 3. WebSocket Speech-to-Text
```
WS http://localhost:8000/ws/stt

Flow:
1. Connect
2. Send JSON metadata (optional): {"language": "en", "segment_id": "test"}
3. Send binary audio data
4. Send empty frame to signal end
5. Receive transcription JSON
6. Connection closes
```

### 4. API Documentation
```
GET http://localhost:8000/docs    # Swagger UI
GET http://localhost:8000/redoc   # ReDoc
```

## Configuration

### Environment Variables
```bash
# Whisper Model Configuration
WHISPER_MODEL=small              # Model size
WHISPER_DEVICE=cpu              # Processing device
WHISPER_COMPUTE_TYPE=int8       # Precision

# Server Configuration
HOST=0.0.0.0                    # Bind address
PORT=8000                       # Port number
WORKERS=4                       # Worker processes
```

### Model Options
| Model | Size | RAM | Speed | Accuracy |
|-------|------|-----|-------|----------|
| tiny  | 39MB | ~1GB | Fastest | Lower |
| base  | 142MB | ~1GB | Fast | Good |
| small | 466MB | ~2GB | Medium | Better |
| medium| 1.5GB | ~5GB | Slower | Good |
| large | 2.9GB | ~10GB| Slowest | Best |

## Docker Configuration

### Production Dockerfile
```dockerfile
# Multi-stage build
FROM python:3.9-slim AS builder
# Install build dependencies and Python packages

FROM python:3.9-slim AS production
# Runtime dependencies and application
```

### Key Features
- **Multi-stage build** - Smaller final image
- **Non-root user** - Security best practice
- **Health checks** - Monitoring ready
- **Environment variables** - Configurable deployment

### Docker Compose
```yaml
services:
  stt-backend:
    build: ./backend
    environment:
      - WHISPER_MODEL=small
      - WHISPER_DEVICE=cpu
    ports:
      - "8000:8000"
    healthcheck:
      test: ["CMD", "curl", "-f", "http://localhost:8000/health"]
      interval: 30s
      retries: 3
```

## Testing

### Unit Testing
```bash
cd backend
python -m pytest tests/
```

### Integration Testing
```bash
# Test HTTP endpoint
python scripts/test_http.py

# Test WebSocket
python scripts/test_websocket.py
```

### Load Testing
```bash
# Install test tools
pip install locust

# Run load tests
locust -f tests/load_test.py --host=http://localhost:8000
```

### Manual Testing
```bash
# Health check
curl http://localhost:8000/health

# Test with sample audio
curl -X POST http://localhost:8000/stt \
  -F "audio=@media/test_hello.wav" \
  -F "language=en"

# WebSocket test (use WebSocket client)
wscat -c ws://localhost:8000/ws/stt
```

## Performance Optimization

### Model Selection
- **Development**: `tiny` or `base` model
- **Production**: `small` model (default)
- **High Accuracy**: `medium` or `large` model

### Hardware Optimization
```bash
# GPU acceleration (if available)
export WHISPER_DEVICE=cuda

# CPU optimization
export WHISPER_COMPUTE_TYPE=int8  # Lower precision, faster
```

### Server Optimization
```bash
# Multiple workers
uvicorn app.main:app --host 0.0.0.0 --port 8000 --workers 4

# Production server
gunicorn app.main:app -w 4 -k uvicorn.workers.UvicornWorker
```

## Production Deployment

### Docker Production
```bash
# Build and run
cd backend/docker
docker compose -f docker-compose.prod.yml up -d

# Monitor
docker compose logs -f
docker compose ps
```

### Kubernetes Deployment
```yaml
apiVersion: apps/v1
kind: Deployment
metadata:
  name: stt-backend
spec:
  replicas: 3
  selector:
    matchLabels:
      app: stt-backend
  template:
    spec:
      containers:
      - name: stt-backend
        image: laas-stt:latest
        ports:
        - containerPort: 8000
        env:
        - name: WHISPER_MODEL
          value: "small"
        resources:
          requests:
            memory: "2Gi"
            cpu: "1"
          limits:
            memory: "4Gi"
            cpu: "2"
```

### Cloud Deployment
```bash
# AWS ECS
docker build -t laas-stt .
aws ecr get-login-password | docker login --username AWS --password-stdin <account>.dkr.ecr.<region>.amazonaws.com
docker push <account>.dkr.ecr.<region>.amazonaws.com/laas-stt

# Google Cloud Run
gcloud builds submit --tag gcr.io/project-id/laas-stt
gcloud run deploy laas-stt --image gcr.io/project-id/laas-stt --platform managed
```

## Monitoring and Logging

### Health Monitoring
```bash
# Health check endpoint
curl http://localhost:8000/health

# Docker health check
docker compose exec stt-backend curl http://localhost:8000/health
```

### Logging
```python
# Application logging
import logging
logging.basicConfig(level=logging.INFO)
logger = logging.getLogger(__name__)

@app.post("/stt")
async def transcribe(...):
    logger.info(f"Processing audio: {len(audio_data)} bytes")
```

### Metrics Collection
```python
# Add Prometheus metrics
from prometheus_client import Counter, Histogram

REQUEST_COUNT = Counter('stt_requests_total', 'Total STT requests')
TRANSCRIPTION_TIME = Histogram('stt_transcription_seconds', 'Transcription time')

@app.post("/stt")
async def transcribe(...):
    REQUEST_COUNT.inc()
    with TRANSCRIPTION_TIME.time():
        # Transcription logic
```

## Security Considerations

### Authentication
```python
# Add JWT authentication
from fastapi import Depends, HTTPException
from fastapi.security import HTTPBearer

security = HTTPBearer()

@app.post("/stt")
async def transcribe(
    audio: UploadFile = File(...),
    token: str = Depends(security)
):
    # Verify token and process
```

### Rate Limiting
```python
# Add rate limiting
from slowapi import Limiter
from slowapi.util import get_remote_address

limiter = Limiter(key_func=get_remote_address)

@app.post("/stt")
@limiter.limit("10/minute")
async def transcribe(...):
```

### Input Validation
```python
# Validate file size and format
MAX_FILE_SIZE = 25 * 1024 * 1024  # 25MB

@app.post("/stt")
async def transcribe(
    audio: UploadFile = File(...),
):
    if audio.size > MAX_FILE_SIZE:
        raise HTTPException(400, "File too large")
    
    if not audio.content_type.startswith('audio/'):
        raise HTTPException(400, "Invalid file type")
```

## Troubleshooting

### Common Issues

#### Model Loading Failures
```bash
# Check model availability
python -c "from faster_whisper import WhisperModel; print('OK')"

# Verify model size
export WHISPER_MODEL=tiny  # Start with smaller model
```

#### Memory Issues
```bash
# Monitor memory usage
docker stats

# Reduce model size
export WHISPER_MODEL=tiny
export WHISPER_COMPUTE_TYPE=int8
```

#### Audio Processing Errors
```bash
# Check FFmpeg installation
ffmpeg -version

# Test audio file
ffmpeg -i media/test.wav -c pcm_s16le output_test.wav
```

#### Docker Build Issues
```bash
# Clean and rebuild
docker system prune -a
docker compose build --no-cache

# Check logs
docker compose logs stt-backend
```

### Performance Issues
```bash
# Monitor CPU usage
top -p $(pgrep -f uvicorn)

# Profile application
python -m cProfile -o profile.stats app/main.py

# Use smaller model
export WHISPER_MODEL=tiny
```

## Scaling Considerations

### Horizontal Scaling
```bash
# Multiple instances
docker compose up --scale stt-backend=3

# Load balancer configuration
nginx:
  image: nginx:alpine
  ports:
    - "80:80"
  volumes:
    - ./nginx.conf:/etc/nginx/nginx.conf
```

### Model Caching
```python
# Cache model in memory
import functools

@functools.lru_cache(maxsize=1)
def get_model():
    return WhisperModel(MODEL_SIZE, device=MODEL_DEVICE)
```

### Database Integration
```python
# Store transcriptions
from sqlalchemy import create_engine

DATABASE_URL = "postgresql://user:pass@localhost/stt_db"
engine = create_engine(DATABASE_URL)

@app.post("/stt")
async def transcribe(...):
    # Process audio
    result = {"text": transcription, "timestamp": datetime.now()}
    # Store in database
    # ...
```

## Next Steps

### Enhancements
1. **Add authentication** - JWT or API keys
2. **Implement caching** - Redis for common transcriptions
3. **Add batch processing** - Handle multiple files
4. **Support more formats** - Additional audio codecs
5. **Add language detection** - Auto-detect spoken language

### Advanced Features
1. **Speaker diarization** - Identify different speakers
2. **Custom models** - Fine-tuned Whisper models
3. **Real-time streaming** - Live audio transcription
4. **Translation** - Multi-language support
5. **Voice activity detection** - Smart audio segmentation

---

**Production Deployment Summary:**

✅ **Development**: Local Python with venv  
✅ **Testing**: Mock version with Docker (`make simple`)  
✅ **Production**: Full Docker with Whisper (when dependencies fixed)  
✅ **Scaling**: Horizontal scaling with load balancer  
✅ **Monitoring**: Health checks and logging  

**Recommended Deployment Path:**
1. Start with `make simple` for testing
2. Fix Docker dependencies for full version
3. Deploy with monitoring and scaling
4. Optimize based on usage patterns
