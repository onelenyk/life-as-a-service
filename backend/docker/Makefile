.PHONY: build run stop clean logs health test shell

# Detect Host IP on macOS (en0 is usually Wi-Fi)
# Fallback to en1 or basic loopback if not found
HOST_IP := $(shell ipconfig getifaddr en0 || ipconfig getifaddr en1 || echo 127.0.0.1)

# Export for docker-compose
export ADVERTISE_IP=$(HOST_IP)

build:
	@echo "Building Main STT Backend..."
	@echo "Detected Host IP: $(HOST_IP)"
	cd main && docker compose build

run:
	@echo "Starting Main STT Backend..."
	@echo "advertising IP: $(HOST_IP)"
	cd main && docker compose up -d

stop:
	@echo "Stopping services..."
	cd main && docker compose down || true

clean:
	@echo "Cleaning up..."
	docker system prune -f
	cd main && docker compose down -v || true

logs:
	cd main && docker compose logs -f

health:
	@echo "Checking health..."
	curl -f http://localhost:8000/health || echo "Not healthy"

test:
	@echo "Testing API..."
	curl -X GET http://localhost:8000/health
	@echo "\nWebSocket endpoint: ws://localhost:8000/ws/stt"
	@echo "Dashboard: http://localhost:8000/dashboard"
	@echo "Docs: http://localhost:8000/docs"

shell:
	cd main && docker compose exec main-stt bash
