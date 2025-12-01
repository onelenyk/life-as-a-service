# Life-as-a-Service Backend Setup Guide

Complete guide for setting up, building, and running the LAAS backend with Docker and local development.

## Table of Contents

1. [Project Overview](#project-overview)
2. [Directory Structure](#directory-structure)
3. [Prerequisites](#prerequisites)
4. [Local Development](#local-development)
5. [Docker Setup](#docker-setup)
6. [Available Services](#available-services)
7. [Management Commands](#management-commands)
8. [API Documentation](#api-documentation)
9. [Troubleshooting](#troubleshooting)

## Project Overview

This project provides a speech-to-text (STT) backend using FastAPI and Whisper model, with multiple deployment options:

- **Hello World**: Simple FastAPI app for testing
- **Simple Backend**: Mock STT service (no Whisper dependencies)
- **Full Backend**: Complete STT with Whisper model
- **FastAPI Backend**: Using pre-built FastAPI Docker image

## Directory Structure

```
life-as-a-service/
├── backend/                    # Main backend application
│   ├── app/                   # Python applications
│   │   ├── hello_world.py    # Hello World FastAPI app
│   │   ├── main-minimal.py   # Simple STT (mock)
│   │   └── main.py           # Full STT with Whisper
│   ├── docker/                # Docker configurations
│   │   ├── hello/            # Hello World Docker setup
│   │   ├── simple/           # Simple backend setup
│   │   ├── full/             # Full backend setup
│   │   ├── fastapi/          # Pre-built FastAPI setup
│   │   ├── Makefile          # Management commands
│   │   └── .dockerignore     # Docker ignore rules
│   ├── scripts/              # Test scripts
│   ├── media/                # Test audio files
│   ├── tests/                # Unit tests
│   ├── requirements.txt      # Full dependencies
│   ├── requirements-minimal.txt  # Minimal dependencies
│   └── requirements-hello.txt   # Hello World dependencies
├── run_backend.sh            # macOS/Linux startup script
├── run_backend.bat           # Windows startup script
└── PROJECT_SETUP_GUIDE.md   # This file
```

## Prerequisites

### System Requirements
- Python 3.9+
- Docker Desktop (for container deployment)
- Git

### Install Docker Desktop
```bash
# macOS
brew install --cask docker

# Or download from https://www.docker.com/products/docker-desktop
```

### Verify Installation
```bash
docker --version
docker compose version
python3 --version
```

## Local Development

### Quick Start (Hello World)

1. **Install dependencies** (using system Python, no venv needed):
```bash
cd backend
python3 -m pip install fastapi uvicorn
```

2. **Run the app**:
```bash
python3 -m uvicorn app.hello_world:app --host 0.0.0.0 --port 8000
```

3. **Test it**:
- Open http://localhost:8000
- Open http://localhost:8000/docs for API documentation

### Using Virtual Environment (Optional)

If you prefer isolated environments:

```bash
cd backend
python3 -m venv .venv
source .venv/bin/activate  # On Windows: .venv\Scripts\activate
pip install -r requirements-hello.txt
uvicorn app.hello_world:app --host 0.0.0.0 --port 8000
```

## Docker Setup

### Quick Start with Hello World

```bash
cd backend/docker
make hello
```

This will:
1. Build the Docker image
2. Start the container
3. Test the endpoints

### Individual Commands

```bash
# Build only
make build-hello

# Run only
make run-hello

# Test
make test-hello

# View logs
make logs-hello

# Stop
make stop
```

### Available Docker Services

#### 1. Hello World App
```bash
make hello
```
- Simple FastAPI app
- Perfect for testing
- Minimal dependencies

#### 2. Simple Backend (Mock STT)
```bash
make simple
```
- Mock speech-to-text
- No Whisper dependencies
- Fast startup

#### 3. FastAPI Backend (Pre-built)
```bash
make fastapi
```
- Uses pre-built FastAPI image
- Optimized for production
- Faster builds

#### 4. Full Backend (with Whisper)
```bash
# Build manually (complex dependencies)
cd backend/docker/full
docker build -f Dockerfile -t laas-backend-full .
docker run -p 8000:8000 laas-backend-full
```

## Management Commands

### Docker Management
```bash
cd backend/docker

# Build and run services
make hello          # Hello World
make simple         # Simple Backend
make fastapi        # FastAPI Backend

# Stop all services
make stop

# Clean up
make clean

# View containers
make ps

# View logs
make logs-hello
make logs-simple
make logs-fastapi

# Health checks
make health-hello
make health-simple
make health-fastapi

# Test APIs
make test-hello
make test-simple
make test-fastapi

# Shell access
make shell-hello
make shell-simple
make shell-fastapi
```

### Local Development Commands
```bash
# Run different apps locally
cd backend

# Hello World
uvicorn app.hello_world:app --host 0.0.0.0 --port 8000

# Simple Backend
uvicorn app.main-minimal:app --host 0.0.0.0 --port 8000

# Full Backend (requires Whisper)
uvicorn app.main:app --host 0.0.0.0 --port 8000
```

## API Documentation

### Hello World API
- **Base URL**: http://localhost:8000
- **Docs**: http://localhost:8000/docs
- **Health**: http://localhost:8000/health

#### Endpoints:
- `GET /` - Hello World message
- `GET /hello` - General greeting
- `GET /hello/{name}` - Personalized greeting
- `GET /health` - Health check

### Simple Backend API (Mock STT)
- **Base URL**: http://localhost:8000
- **Docs**: http://localhost:8000/docs
- **Health**: http://localhost:8000/health

#### Endpoints:
- `GET /health` - Health check
- `POST /stt` - Mock speech-to-text (HTTP)
- `WS /ws/stt` - Mock speech-to-text (WebSocket)

### Full Backend API (Real STT)
- **Base URL**: http://localhost:8000
- **Docs**: http://localhost:8000/docs
- **Health**: http://localhost:8000/health

#### Endpoints:
- `GET /health` - Health check
- `POST /stt` - Real speech-to-text (HTTP)
- `WS /ws/stt` - Real speech-to-text (WebSocket)

## Environment Variables

### Whisper Model Configuration
```bash
# For Full Backend
export WHISPER_MODEL=base          # Model size: tiny, base, small, medium, large
export WHISPER_DEVICE=cpu          # Device: cpu, cuda
export WHISPER_COMPUTE_TYPE=int8   # Precision: int8, float16, float32
```

## Troubleshooting

### Common Issues

#### 1. Docker Build Failures
```bash
# Clean Docker cache
docker system prune -a

# Rebuild without cache
docker compose build --no-cache
```

#### 2. Port Already in Use
```bash
# Find process using port 8000
lsof -i :8000

# Kill process
kill -9 <PID>

# Or use different port
uvicorn app.hello_world:app --host 0.0.0.0 --port 8001
```

#### 3. Permission Issues
```bash
# Fix Docker permissions (macOS/Linux)
sudo chown -R $USER:/usr/local/bin/docker-compose
```

#### 4. Python Package Issues
```bash
# Clear pip cache
pip cache purge

# Reinstall packages
pip uninstall fastapi uvicorn
pip install fastapi uvicorn
```

### Getting Help

1. **Check logs**: `make logs-hello` (or appropriate service)
2. **Health check**: `make health-hello`
3. **Container status**: `docker ps`
4. **Test endpoints**: `make test-hello`

## Development Workflow

### 1. Development (Local)
```bash
cd backend
# Make changes to code
python3 -m uvicorn app.hello_world:app --host 0.0.0.0 --port 8000 --reload
```

### 2. Testing (Docker)
```bash
cd backend/docker
make hello
make test-hello
```

### 3. Production Deployment
```bash
cd backend/docker
# Use production configuration
docker compose -f docker-compose.prod.yml up -d
```

## Best Practices

1. **Use Docker for production** - Consistent environment
2. **Use local Python for development** - Faster iteration
3. **Test with both** - Ensure compatibility
4. **Keep dependencies minimal** - Smaller Docker images
5. **Use health checks** - Monitor service status
6. **Document APIs** - Use FastAPI's auto-docs

## Next Steps

1. **Explore the APIs** - Visit http://localhost:8000/docs
2. **Test different services** - Try `make simple` or `make fastapi`
3. **Add new features** - Extend the Hello World app
4. **Set up CI/CD** - Automate builds and deployments
5. **Monitor production** - Add logging and metrics

---

**Happy coding! 🚀**

This setup provides a solid foundation for developing and deploying Python web applications with Docker.
