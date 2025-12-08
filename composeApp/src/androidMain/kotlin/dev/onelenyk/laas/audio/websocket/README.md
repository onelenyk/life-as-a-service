# WebSocket Architecture - Layer Organization

## Overview
This module implements a clean layered architecture for WebSocket communication in the LAAS Android app.

## Layer Structure

### /service/
**Purpose:** Low-level WebSocket communication and network protocols
- `WebSocketService.kt` - Interface defining WebSocket operations
- `KtorWebSocketService.kt` - Ktor-based implementation for WebSocket communication

**Responsibilities:**
- Establishing WebSocket connections
- Sending/receiving raw data
- Connection lifecycle management
- Health checking

### /messages/
**Purpose:** Data models and message serialization/parsing
- `WebSocketMessages.kt` - Message types, serialization, and parsing logic

**Responsibilities:**
- Define WebSocket message structures
- JSON serialization/deserialization
- Message validation and parsing

### /state/
**Purpose:** State management and health monitoring
- `WebSocketState.kt` - State data classes and event definitions
- `WebSocketStateManager.kt` - State machine for WebSocket lifecycle
- `WebSocketHealthChecker.kt` - Connection health monitoring

**Responsibilities:**
- Manage connection state
- Handle state transitions
- Monitor connection health
- Process state change events

### /manager/
**Purpose:** High-level business logic and orchestration
- `WebSocketAudioManager.kt` - Main API for WebSocket operations

**Responsibilities:**
- Coordinate between service, state, and messages
- Handle session management
- Process business logic
- Provide clean API to UI layer

## Architecture Flow

```
UI Layer → WebSocketAudioManager → WebSocketService
             ↓                           ↓
       WebSocketStateManager ←←←←←←←←←←← ServiceWebSocketEvent
             ↓                           ↓
       WebSocketHealthChecker ←←←←←←←←← KtorWebSocketService
             ↓
       WebSocketMessages (parsing)
```

## Key Design Principles

1. **Single Responsibility** - Each layer has one clear purpose
2. **Dependency Injection** - Clean dependency management with Koin
3. **Reactive Programming** - StateFlow for reactive state updates
4. **Separation of Concerns** - Service ↔ State ↔ Business Logic
5. **Clean Architecture** - UI-independent business logic

## Usage

```kotlin
// Inject the manager
val webSocketManager: WebSocketAudioManager by inject()

// Connect and handle audio
webSocketManager.connect(host, port, useHttps, config)
webSocketManager.sendAudio(audioData)

// Observe state
webSocketManager.connectionState.collect { state ->
    // Handle connection state changes
}
```

## Benefits

- **Maintainable** - Clear layer separation makes changes easier
- **Testable** - Each layer can be unit tested independently
- **Scalable** - Easy to add new features without affecting other layers
- **Reactive** - State changes propagate automatically to UI

