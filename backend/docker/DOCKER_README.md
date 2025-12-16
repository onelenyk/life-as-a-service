# Docker Setup for LAAS Backend

This Docker setup manages the complete build, assembly, and deployment of the FastAPI backend.

## Quick Start

```bash
# Build and run everything
make

# Or step by step:
make build  # Build Docker image
make run    # Start the application
```

## Available Commands

| Command | Description |
|---------|-------------|
| `make` | Build and run (default) |
| `make build` | Build Docker image |
| `make run` | Start application in background |
| `make dev` | Development mode with hot reload |
| `make stop` | Stop application |
| `make logs` | View logs |
| `make health` | Check application health |
| `make test` | Test API endpoints |
| `make clean` | Clean up containers and images |
| `make deploy` | Production deployment |
| `make ps` | Show running containers |
| `make shell` | Enter container shell |

All commands run against `docker-compose.yml` in this folder.

## Architecture

### Multi-stage Docker Build
- **Builder stage**: Installs build dependencies and Python packages
- **Production stage**: Copies only runtime dependencies for smaller image

### Services
- **Backend**: FastAPI application with Whisper model
- **Health checks**: Automatic monitoring
- **Volume mounting**: For development hot-reload

## Environment Variables

- `WHISPER_MODEL`: Model size (base, small, medium, large)
- `WHISPER_DEVICE`: Device type (cpu, cuda)
- `WHISPER_COMPUTE_TYPE`: Compute precision (int8, float16, float32)

## API Endpoints

- `GET /health` - Health check
- `POST /stt/jobs` - Speech-to-text (HTTP)
See `../CURRENT_STATE.md` for the full backend contract.

## Access

- **Application**: http://localhost:8000
- **API Docs**: http://localhost:8000/docs
- **ReDoc**: http://localhost:8000/redoc

## Production Deployment

```bash
make deploy
```

This uses the production configuration with:
- Resource limits
- Optimized Docker image
- Health monitoring
- Automatic restarts
