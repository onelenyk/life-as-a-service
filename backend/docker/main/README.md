# Main STT Backend Docker Setup

Production-ready Docker configuration for the WebSocket-only Speech-to-Text backend.

## Overview

This Docker setup provides a complete, versioned deployment of the main STT application with:
- **WebSocket-only** speech-to-text service
- **Real Whisper** model integration
- **Version-pinned** dependencies for reproducible builds
- **Production-ready** security and monitoring

## Architecture

```
Dockerfile (Multi-stage)
├── Python 3.9.19 (specific version)
├── Ubuntu 22.04 FFmpeg libraries (pinned)
├── Python packages (exact versions)
└── Non-root user execution

docker-compose.yml
├── Port mapping (8000:8000)
├── Environment variables
├── Health checks
└── Restart policy
```

## Specifications

### Base Image
- **Python**: `3.9.19-slim` (specific patch version)
- **OS**: Ubuntu 22.04 (via slim base)

### System Dependencies (Pinned)
```dockerfile
build-essential=12.9
pkg-config=0.29.2-1
ffmpeg=7:4.4.0-0ubuntu0.22.04.1
libavformat-dev=7:4.4.0-0ubuntu0.22.04.1
libavcodec-dev=7:4.4.0-0ubuntu0.22.04.1
libavdevice-dev=7:4.4.0-0ubuntu0.22.04.1
libavutil-dev=7:4.4.0-0ubuntu0.22.04.1
libavfilter-dev=7:4.4.0-0ubuntu0.22.04.1
libswscale-dev=7:4.4.0-0ubuntu0.22.04.1
libswresample-dev=7:4.4.0-0ubuntu0.22.04.1
curl=7.81.0-1ubuntu1.10
```

### Python Dependencies (Exact Versions)
```dockerfile
pip==25.3
fastapi==0.115.0
uvicorn[standard]==0.30.0
faster-whisper==1.0.0
python-dotenv==1.0.1
```

### Environment Variables
```yaml
WHISPER_MODEL: base
WHISPER_DEVICE: cpu
WHISPER_COMPUTE_TYPE: int8
PYTHONPATH: /app
```

## Build Process

### Layer Caching Strategy
1. **System dependencies** (changes rarely)
2. **Python dependencies** (changes sometimes)
3. **Application code** (changes frequently)

### Security Features
- **Non-root user** execution
- **Minimal base image** (slim variant)
- **No build tools** in final image
- **Health checks** for monitoring

## Usage

### Quick Start
```bash
cd backend/docker
make main
```

### Individual Commands
```bash
# Build only
make build-main

# Run only
make run-main

# Check health
make health-main

# View logs
make logs-main

# Enter container
make shell-main

# Stop service
make stop
```

### Manual Docker Commands
```bash
# Build image
docker build -f docker/main/Dockerfile -t laas-stt-main .

# Run container
docker run -d \
  --name laas-stt-main \
  -p 8000:8000 \
  -e WHISPER_MODEL=base \
  -e WHISPER_DEVICE=cpu \
  laas-stt-main

# View logs
docker logs -f laas-stt-main

# Stop container
docker stop laas-stt-main
```

## Configuration

### Whisper Model Settings
```yaml
# docker-compose.yml
environment:
  - WHISPER_MODEL=tiny          # tiny, base, small, medium, large
  - WHISPER_DEVICE=cpu          # cpu, cuda
  - WHISPER_COMPUTE_TYPE=int8   # int8, float16, float32
```

### Resource Limits (Advanced)
```yaml
# Add to docker-compose.yml
deploy:
  resources:
    limits:
      memory: 4G
      cpus: '2'
    reservations:
      memory: 2G
      cpus: '1'
```

## Health Monitoring

### Health Check Endpoint
```bash
curl http://localhost:8000/health
```

### Response
```json
{
  "status": "ok",
  "model": "base",
  "websocket_only": true,
  "model_loaded": true
}
```

### Docker Health Status
```bash
docker ps --format "table {{.Names}}\t{{.Status}}"
```

## API Endpoints

### WebSocket STT
```
ws://localhost:8000/ws/stt
```

### Health Check
```
GET http://localhost:8000/health
```

### API Documentation
```
http://localhost:8000/docs
```

## Troubleshooting

### Build Issues
```bash
# Clean Docker cache
docker system prune -a

# Rebuild without cache
docker build --no-cache -f docker/main/Dockerfile -t laas-stt-main .
```

### Runtime Issues
```bash
# Check container logs
docker logs laas-stt-main

# Enter container for debugging
docker exec -it laas-stt-main bash

# Check health status
docker inspect laas-stt-main | grep Health
```

### Common Problems

#### Model Loading Failures
```bash
# Check model availability
docker exec laas-stt-main python -c "from faster_whisper import WhisperModel; print('OK')"
```

#### FFmpeg Issues
```bash
# Verify FFmpeg installation
docker exec laas-stt-main ffmpeg -version
```

#### Memory Issues
```bash
# Monitor memory usage
docker stats laas-stt-main

# Use smaller model
docker stop laas-stt-main
docker run -d --name laas-stt-main -e WHISPER_MODEL=tiny laas-stt-main
```

## Production Considerations

### Scaling
```bash
# Horizontal scaling
docker compose up --scale main-stt=3

# Add load balancer (nginx, traefik, etc.)
```

### Persistence
```yaml
# Add volumes for logs or models
volumes:
  - ./logs:/app/logs
  - ./models:/app/models
```

### Monitoring
```yaml
# Add metrics collection
services:
  main-stt:
    # ... existing config
    labels:
      - "prometheus.io/scrape=true"
      - "prometheus.io/port=9090"
```

### Security
```yaml
# Add network isolation
networks:
  - stt-network
  - monitoring-network

# Add secrets
secrets:
  - whisper_model_key
```

## Version Management

### Tagging Strategy
```bash
# Semantic versioning
docker tag laas-stt-main laas-stt-main:1.0.0
docker tag laas-stt-main laas-stt-main:latest

# Release tagging
docker tag laas-stt-main laas-stt-main:v1.0.0-prod
```

### Version Updates
1. Update package versions in Dockerfile
2. Update requirements.txt
3. Test with new versions
4. Update image tags
5. Deploy with rollback plan

## Development vs Production

### Development
```bash
# Use local code
docker run -v $(pwd)/app:/app/app laas-stt-main

# Enable auto-reload
docker run -e RELOAD=true laas-stt-main
```

### Production
```bash
# Use specific image version
docker run laas-stt-main:1.0.0

# Add resource limits
docker run --memory=4g --cpus=2 laas-stt-main
```

---

## Summary

This Docker setup provides:
- ✅ **Reproducible builds** with pinned versions
- ✅ **Production security** with non-root execution
- ✅ **Health monitoring** with built-in checks
- ✅ **Easy scaling** with compose support
- ✅ **Troubleshooting tools** and documentation

Ready for production deployment! 🚀
