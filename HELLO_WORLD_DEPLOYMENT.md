# Hello World App Deployment Guide

Complete step-by-step guide to build and deploy the Hello World FastAPI application.

## Overview

Simple FastAPI application with basic endpoints for testing and demonstration.

**Features:**
- FastAPI web framework
- CORS enabled for development
- Multiple greeting endpoints
- Health check endpoint
- Auto-generated API documentation

## Quick Start

### Option 1: Local Development (Fastest)

```bash
# Navigate to backend directory
cd backend

# Install dependencies (system Python, no venv needed)
python3 -m pip install fastapi uvicorn

# Run the app
python3 -m uvicorn app.hello_world:app --host 0.0.0.0 --port 8000

# Test it
curl http://localhost:8000
```

### Option 2: Docker Deployment (Production Ready)

```bash
# Navigate to Docker directory
cd backend/docker

# Build and run with one command
make hello

# Test it
make test-hello
```

## Local Development Setup

### Prerequisites
- Python 3.9+
- FastAPI and Uvicorn

### Step 1: Install Dependencies
```bash
cd backend
python3 -m pip install fastapi uvicorn
```

### Step 2: Run the Application
```bash
python3 -m uvicorn app.hello_world:app --host 0.0.0.0 --port 8000
```

### Step 3: Test the Endpoints
```bash
# Basic greeting
curl http://localhost:8000

# Personalized greeting
curl http://localhost:8000/hello/John

# Health check
curl http://localhost:8000/health

# API documentation (browser)
open http://localhost:8000/docs
```

### Step 4: Development with Auto-reload
```bash
python3 -m uvicorn app.hello_world:app --host 0.0.0.0 --port 8000 --reload
```

## Docker Deployment Setup

### Prerequisites
- Docker Desktop installed and running

### Step 1: Build Docker Image
```bash
cd backend/docker
make build-hello
```

### Step 2: Run Container
```bash
make run-hello
```

### Step 3: Verify Deployment
```bash
# Health check
make health-hello

# Test endpoints
make test-hello

# View logs
make logs-hello
```

### Step 4: One-Command Deployment
```bash
# Build and run in one step
make hello
```

## Application Structure

### Code Location
```
backend/app/hello_world.py
```

### Key Components
```python
# FastAPI app instance
app = FastAPI(title="Hello World API", version="1.0.0")

# CORS middleware
app.add_middleware(CORSMiddleware, ...)

# Endpoints
@app.get("/")                    # Basic greeting
@app.get("/hello")              # General hello
@app.get("/hello/{name}")       # Personalized
@app.get("/health")             # Health check
```

### Dependencies
```
backend/requirements-hello.txt
├── fastapi==0.115.0
└── uvicorn[standard]==0.0.30
```

### Docker Configuration
```
backend/docker/hello/
├── Dockerfile.hello           # Build instructions
└── docker-compose.yml        # Service configuration
```

## Available Endpoints

### 1. Root Endpoint
```
GET http://localhost:8000
Response: {"message": "Hello, World!"}
```

### 2. Hello Endpoint
```
GET http://localhost:8000/hello
Response: {"message": "Hello from FastAPI!"}
```

### 3. Personalized Hello
```
GET http://localhost:8000/hello/{name}
Response: {"message": "Hello, {name}!"}
```

### 4. Health Check
```
GET http://localhost:8000/health
Response: {"status": "healthy", "service": "hello-world"}
```

### 5. API Documentation
```
GET http://localhost:8000/docs
Interactive Swagger UI
```

### 6. Alternative Documentation
```
GET http://localhost:8000/redoc
ReDoc documentation
```

## Docker Details

### Dockerfile Breakdown
```dockerfile
FROM python:3.9-slim          # Base image
WORKDIR /app                   # Working directory
RUN apt-get install curl       # Health check tool
COPY requirements-hello.txt .  # Dependencies first
RUN pip install -r requirements-hello.txt  # Install packages
COPY app/hello_world.py ./app/ # Application code
RUN useradd app                # Security: non-root user
USER app                       # Switch to non-root
EXPOSE 8000                    # Port
HEALTHCHECK ...                # Health monitoring
CMD ["uvicorn", "app.hello_world:app", "--host", "0.0.0.0", "--port", "8000"]
```

### Docker Compose Configuration
```yaml
services:
  hello-world:
    build: 
      context: ../..
      dockerfile: docker/hello/Dockerfile.hello
    ports:
      - "8000:8000"
    restart: unless-stopped
    healthcheck:
      test: ["CMD", "curl", "-f", "http://localhost:8000/health"]
      interval: 30s
      timeout: 10s
      retries: 3
```

## Management Commands

### Docker Commands
```bash
cd backend/docker

# Build and run
make hello                    # Full deployment
make build-hello              # Build only
make run-hello                # Run only

# Testing
make test-hello               # Test all endpoints
make health-hello             # Health check

# Monitoring
make logs-hello               # View logs
make ps                       # Running containers
make shell-hello              # Enter container

# Cleanup
make stop                     # Stop services
make clean                    # Clean containers/images
```

### Local Commands
```bash
cd backend

# Run with auto-reload for development
uvicorn app.hello_world:app --host 0.0.0.0 --port 8000 --reload

# Run production-style
uvicorn app.hello_world:app --host 0.0.0.0 --port 8000 --workers 4
```

## Testing

### Manual Testing
```bash
# Test all endpoints
curl http://localhost:8000
curl http://localhost:8000/hello
curl http://localhost:8000/hello/World
curl http://localhost:8000/health
```

### Automated Testing
```bash
cd backend/docker
make test-hello
```

### Browser Testing
1. Open http://localhost:8000/docs
2. Try each endpoint in the interactive UI
3. Check health status

## Production Considerations

### Security
- Runs as non-root user in Docker
- CORS configured (adjust for production)
- Health checks enabled

### Performance
- Lightweight Alpine base image
- Minimal dependencies
- Fast startup time

### Monitoring
- Health check endpoint
- Container restart policy
- Log aggregation ready

### Scaling
```bash
# Scale horizontally
docker compose up --scale hello-world=3

# Or use production orchestrator (Kubernetes, etc.)
```

## Troubleshooting

### Common Issues

#### Port Already in Use
```bash
# Find process
lsof -i :8000

# Kill process
kill -9 <PID>

# Or use different port
uvicorn app.hello_world:app --host 0.0.0.0 --port 8001
```

#### Docker Build Issues
```bash
# Clean and rebuild
docker system prune -a
make build-hello
```

#### Container Won't Start
```bash
# Check logs
make logs-hello

# Check container status
docker ps -a
```

#### Health Check Failing
```bash
# Manual health check
curl http://localhost:8000/health

# Check if service is running
make ps
```

## Next Steps

### Enhancements
1. **Add authentication** - JWT or OAuth
2. **Database integration** - PostgreSQL or MongoDB
3. **Logging** - Structured logging with levels
4. **Metrics** - Prometheus integration
5. **CI/CD** - GitHub Actions or GitLab CI

### Deployment Options
1. **Cloud platforms** - AWS, GCP, Azure
2. **Container orchestration** - Kubernetes
3. **Serverless** - AWS Lambda, Google Cloud Functions
4. **PaaS** - Heroku, Vercel, Railway

---

**Deployment Summary:**

✅ **Local**: 2 commands (install + run)  
✅ **Docker**: 1 command (`make hello`)  
✅ **Testing**: Automated with `make test-hello`  
✅ **Production**: Ready with health checks and monitoring  

**Choose your deployment method based on needs:**
- **Development**: Local Python with auto-reload
- **Testing**: Docker for consistent environment
- **Production**: Docker with monitoring and scaling
