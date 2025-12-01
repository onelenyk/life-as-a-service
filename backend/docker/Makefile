.PHONY: build-hello build-simple build-main run-hello run-simple run-main clean logs health test

# Hello World App
build-hello:
	@echo "Building Hello World Docker image..."
	cd hello && docker compose build

run-hello:
	@echo "Starting Hello World app..."
	cd hello && docker compose up -d

# Simple Backend (Mock STT)
build-simple:
	@echo "Building Simple Backend Docker image..."
	cd simple && docker compose build

run-simple:
	@echo "Starting Simple Backend..."
	cd simple && docker compose up -d

# Main STT Backend (WebSocket-only)
build-main:
	@echo "Building Main STT Docker image..."
	cd main && docker compose build

run-main:
	@echo "Starting Main STT Backend..."
	cd main && docker compose up -d

# Stop all services
stop:
	@echo "Stopping all services..."
	cd hello && docker compose down || true
	cd simple && docker compose down || true
	cd main && docker compose down || true

# Clean up containers and images
clean:
	@echo "Cleaning up..."
	docker system prune -f
	cd hello && docker compose down -v || true
	cd simple && docker compose down -v || true
	cd main && docker compose down -v || true

# Show logs
logs-hello:
	cd hello && docker compose logs -f

logs-simple:
	cd simple && docker compose logs -f

logs-main:
	cd main && docker compose logs -f

# Check health
health-hello:
	@echo "Checking Hello World health..."
	curl -f http://localhost:8000/health || echo "Hello World not healthy"

health-simple:
	@echo "Checking Simple Backend health..."
	curl -f http://localhost:8000/health || echo "Simple Backend not healthy"

health-main:
	@echo "Checking Main STT health..."
	curl -f http://localhost:8000/health || echo "Main STT not healthy"

# Test the APIs
test-hello:
	@echo "Testing Hello World API..."
	curl -X GET http://localhost:8000/
	curl -X GET http://localhost:8000/hello/World
	@echo "API docs available at: http://localhost:8000/docs"

test-simple:
	@echo "Testing Simple Backend API..."
	curl -X GET http://localhost:8000/health
	@echo "API docs available at: http://localhost:8000/docs"

test-main:
	@echo "Testing Main STT API..."
	curl -X GET http://localhost:8000/health
	@echo "WebSocket endpoint: ws://localhost:8000/ws/stt"
	@echo "API docs available at: http://localhost:8000/docs"

# Show running containers
ps:
	docker ps

# Enter container shell
shell-hello:
	cd hello && docker compose exec hello-world bash

shell-simple:
	cd simple && docker compose exec backend-simple bash

shell-main:
	cd main && docker compose exec main-stt bash

# Quick start - build and run services
hello: build-hello run-hello

simple: build-simple run-simple

main: build-main run-main
