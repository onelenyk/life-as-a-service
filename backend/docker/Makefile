.PHONY: build run stop clean logs health test test-verbose smoke shell

# Detect Host IP on macOS (en0 is usually Wi-Fi)
# Fallback to en1 or basic loopback if not found
HOST_IP := $(shell ipconfig getifaddr en0 || ipconfig getifaddr en1 || echo 127.0.0.1)

PYTEST_ARGS ?= -q

# Export for docker-compose
export ADVERTISE_IP=$(HOST_IP)

build:
	@echo "Building Main STT Backend..."
	@echo "Detected Host IP: $(HOST_IP)"
	docker compose -f docker-compose.yml build

run:
	@echo "Starting Main STT Backend..."
	@echo "advertising IP: $(HOST_IP)"
	docker compose -f docker-compose.yml up -d

stop:
	@echo "Stopping services..."
	docker compose -f docker-compose.yml down || true

clean:
	@echo "Cleaning up..."
	docker system prune -f
	docker compose -f docker-compose.yml down -v || true

logs:
	docker compose -f docker-compose.yml logs -f

health:
	@echo "Checking health..."
	curl -f http://localhost:8000/health || echo "Not healthy"

test:
	@echo "Running pytest inside container..."
	$(MAKE) build
	$(MAKE) run
	docker compose -f docker-compose.yml exec main-stt python -m pytest $(PYTEST_ARGS)

test-verbose:
	$(MAKE) test PYTEST_ARGS='-vv -s'

smoke:
	@echo "Testing API..."
	curl -X GET http://localhost:8000/health
	@echo "\nHTTP STT endpoint: POST http://localhost:8000/stt/jobs"
	@echo "Dashboard: http://localhost:8000/dashboard"
	@echo "Docs: http://localhost:8000/docs"

shell:
	docker compose -f docker-compose.yml exec main-stt bash
