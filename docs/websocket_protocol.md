# WebSocket Protocol Contract

## Overview
This document defines the complete contract between the Android app and the STT (Speech-to-Text) backend server using WebSocket communication.

**Protocol**: WebSocket (ws:// or wss://)  
**Message Format**: JSON  
**Audio Format**: Base64-encoded WAV (16kHz, 16-bit, mono)

---

## Connection Flow

```mermaid
sequenceDiagram
    participant App
    participant Backend
    
    App->>Backend: WebSocket Connect (ws://host:port/ws)
    Backend->>App: Connection Established
    App->>Backend: SessionConfig (language, model)
    Backend->>App: SessionStarted (sessionId)
    
    loop Audio Streaming
        App->>Backend: AudioData (base64, sequence, isFinal)
        Backend->>App: PartialResult (text) [optional]
    end
    
    App->>Backend: AudioData (isFinal=true)
    Backend->>App: FinalResult (text)
    
    Note over App,Backend: Session can continue or disconnect
    
    App->>Backend: Disconnect
    Backend->>App: Connection Closed
```

---

## Message Types

### 1. App → Backend Messages

#### SessionConfig
**Purpose**: Initialize a new STT session with configuration  
**When**: Immediately after WebSocket connection established

```json
{
  "type": "session_config",
  "language": "uk",
  "model": "base"
}
```

**Fields**:
- `type`: Always `"session_config"`
- `language`: Language code (e.g., "uk", "en", "ru")
- `model`: Model size ("tiny", "base", "small", "medium", "large")

**Expected Response**: `SessionStarted`

---

#### AudioData
**Purpose**: Send audio chunk for transcription  
**When**: During active session, for each audio buffer

```json
{
  "type": "audio_data",
  "audio": "UklGRiQAAABXQVZFZm10IBAAAAABAAEA...",
  "sequence": 42,
  "isFinal": false
}
```

**Fields**:
- `type`: Always `"audio_data"`
- `audio`: Base64-encoded WAV audio data
- `sequence`: Incrementing sequence number (starts at 0)
- `isFinal`: `true` for last chunk, `false` otherwise

**Expected Response**: 
- `PartialResult` (optional, during streaming)
- `FinalResult` (when `isFinal=true`)

---

#### TestMessage
**Purpose**: Test connection and verify backend is responsive  
**When**: During connection testing

```json
{
  "type": "test",
  "message": "ping"
}
```

**Fields**:
- `type`: Always `"test"`
- `message`: Test payload (typically "ping")

**Expected Response**: `TestResponse`

---

### 2. Backend → App Messages

#### SessionStarted
**Purpose**: Confirm session initialization  
**When**: After receiving `SessionConfig`

```json
{
  "type": "session_started",
  "sessionId": "550e8400-e29b-41d4-a716-446655440000",
  "language": "uk",
  "model": "base"
}
```

**Fields**:
- `type`: Always `"session_started"`
- `sessionId`: Unique session identifier (UUID)
- `language`: Confirmed language
- `model`: Confirmed model

**App Action**: Store sessionId, mark session as active

---

#### PartialResult
**Purpose**: Provide intermediate transcription results  
**When**: During audio streaming (optional, backend may skip)

```json
{
  "type": "partial_result",
  "text": "привіт як спра",
  "confidence": 0.85
}
```

**Fields**:
- `type`: Always `"partial_result"`
- `text`: Partial transcription text
- `confidence`: Confidence score (0.0-1.0, optional)

**App Action**: Display as interim result, update UI

---

#### FinalResult
**Purpose**: Provide final transcription result  
**When**: After receiving `AudioData` with `isFinal=true`

```json
{
  "type": "final_result",
  "text": "привіт як справи",
  "confidence": 0.92
}
```

**Fields**:
- `type`: Always `"final_result"`
- `text`: Final transcription text
- `confidence`: Confidence score (0.0-1.0, optional)

**App Action**: Display as final result, save to database

---

#### ErrorMessage
**Purpose**: Report errors during processing  
**When**: Any error occurs (invalid config, processing failure, etc.)

```json
{
  "type": "error",
  "error": "Invalid language code: xyz",
  "code": "INVALID_LANGUAGE"
}
```

**Fields**:
- `type`: Always `"error"`
- `error`: Human-readable error description
- `code`: Error code (optional)

**App Action**: Display error to user, log, potentially disconnect

---

#### TestResponse
**Purpose**: Respond to test message  
**When**: After receiving `TestMessage`

```json
{
  "type": "test_response",
  "message": "pong"
}
```

**Fields**:
- `type`: Always `"test_response"`
- `message`: Echo or response payload

**App Action**: Confirm backend is responsive

---

## Interaction Scenarios

### Scenario 1: Successful Transcription

```
1. App connects to ws://backend:8000/ws
2. App → Backend: SessionConfig {language: "uk", model: "base"}
3. Backend → App: SessionStarted {sessionId: "abc-123"}
4. App → Backend: AudioData {sequence: 0, isFinal: false}
5. Backend → App: PartialResult {text: "при"}
6. App → Backend: AudioData {sequence: 1, isFinal: false}
7. Backend → App: PartialResult {text: "привіт"}
8. App → Backend: AudioData {sequence: 2, isFinal: true}
9. Backend → App: FinalResult {text: "привіт як справи"}
10. App disconnects or continues session
```

---

### Scenario 2: Connection Test

```
1. App connects to ws://backend:8000/ws
2. App → Backend: TestMessage {message: "ping"}
3. Backend → App: TestResponse {message: "pong"}
4. App disconnects
```

---

### Scenario 3: Error Handling

```
1. App connects to ws://backend:8000/ws
2. App → Backend: SessionConfig {language: "invalid", model: "base"}
3. Backend → App: ErrorMessage {error: "Invalid language", code: "INVALID_LANGUAGE"}
4. App displays error and disconnects
```

---

### Scenario 4: Streaming Without Partials

```
1. App connects to ws://backend:8000/ws
2. App → Backend: SessionConfig {language: "uk", model: "base"}
3. Backend → App: SessionStarted {sessionId: "abc-123"}
4. App → Backend: AudioData {sequence: 0, isFinal: false}
5. App → Backend: AudioData {sequence: 1, isFinal: false}
6. App → Backend: AudioData {sequence: 2, isFinal: true}
7. Backend → App: FinalResult {text: "привіт як справи"}
   (No partial results sent)
```

---

## State Management

### App State Machine

```
DISCONNECTED → CONNECTING → CONNECTED → SESSION_ACTIVE → DISCONNECTED
                    ↓            ↓              ↓
                  ERROR ←────────┴──────────────┘
```

**States**:
- `DISCONNECTED`: No connection
- `CONNECTING`: WebSocket connection in progress
- `CONNECTED`: WebSocket connected, awaiting session
- `SESSION_ACTIVE`: Session started, ready for audio
- `ERROR`: Error occurred, connection may be closed

---

## Error Codes

| Code | Description | Recovery |
|------|-------------|----------|
| `INVALID_LANGUAGE` | Unsupported language code | Use valid language |
| `INVALID_MODEL` | Unsupported model | Use valid model |
| `AUDIO_FORMAT_ERROR` | Invalid audio format | Check WAV encoding |
| `SESSION_NOT_FOUND` | Session expired/invalid | Reconnect |
| `PROCESSING_ERROR` | Backend processing failed | Retry or report |
| `RATE_LIMIT` | Too many requests | Slow down |

---

## Audio Requirements

**Format**: WAV (RIFF)  
**Sample Rate**: 16000 Hz  
**Bit Depth**: 16-bit  
**Channels**: 1 (mono)  
**Encoding**: PCM  
**Transport**: Base64-encoded

**Example WAV Header**:
```
RIFF....WAVE
fmt ....
data....
[audio samples]
```

---

## Connection Parameters

**URL Format**: `ws[s]://host:port/ws`  
**Default Port**: 8000  
**Timeout**: 10 seconds for connection  
**Keepalive**: Recommended (ping/pong)  
**Reconnect**: Exponential backoff on failure

---

## Best Practices

### App Side
1. **Sequence Numbers**: Always increment, start at 0
2. **Final Flag**: Set `isFinal=true` only on last chunk
3. **Error Handling**: Always handle `ErrorMessage`
4. **Timeouts**: Implement timeout for responses
5. **Reconnection**: Use exponential backoff
6. **Logging**: Log all messages for debugging

### Backend Side
1. **Session Management**: Clean up expired sessions
2. **Partial Results**: Send if available, but optional
3. **Error Messages**: Always include descriptive error
4. **Validation**: Validate all incoming messages
5. **Rate Limiting**: Protect against abuse
6. **Logging**: Log all sessions and errors
