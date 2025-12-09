# WebSocket Architecture - Binary Protocol Implementation

## Overview
This module implements a high-performance WebSocket client for real-time speech-to-text using binary audio streaming protocol.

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

## Protocol Implementation

The client implements the LAAS STT WebSocket protocol for real-time speech-to-text:

### StartSession (Direct JSON)
```json
{
  "language": "uk",
  "session_id": "optional-custom-session-id"
}
```
**Note:** Sent as direct JSON without "type" wrapper field.

### AudioData (Binary)
```
Format: [16 bytes audio_id] + [16-bit PCM audio data]
- audio_id: 16-byte UUID (big-endian: most-significant 8 bytes first)
- Audio: 16kHz mono, 16-bit signed integer PCM, raw bytes
- Special audio_id: 00000000-0000-0000-0000-000000000000 = EndSession
```

### Server Responses (JSON)
- `session_started` - Session confirmed with assigned session_id
- `partial_result` - Real-time transcription updates with audio_id
- `final_result` - Complete transcription at session end
- `error` - Error notifications with optional audio_id

## Usage

```kotlin
// Inject the manager
val webSocketManager: WebSocketAudioManager by inject()

// Connect with language preference
webSocketManager.connect(host, port, useHttps = false, language = "uk")

// Send audio chunks (binary protocol with UUID headers)
webSocketManager.sendAudio(audioChunk)

// End session (binary message with all-zeros UUID)
webSocketManager.disconnect()

// Observe state and results
webSocketManager.connectionState.collect { state ->
    when {
        state.isConnected -> showConnected()
        state.hasError -> showError(state.lastError)
    }
}

webSocketManager.messages.collect { message ->
    when (message) {
        is SessionStartedMessage -> handleSessionStart(message.sessionId)
        is PartialResultMessage -> updatePartialText(message.text)
        is FinalResultMessage -> showFinalResult(message.text)
        is ErrorMessage -> handleError(message.error)
    }
}
```

## Benefits

- **Maintainable** - Clear layer separation makes changes easier
- **Testable** - Each layer can be unit tested independently
- **Scalable** - Easy to add new features without affecting other layers
- **Reactive** - State changes propagate automatically to UI

