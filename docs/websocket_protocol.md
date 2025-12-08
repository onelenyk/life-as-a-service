# WebSocket Protocol Contract

## Overview
This document defines the complete contract between the Android app and the STT (Speech-to-Text) backend server using WebSocket communication.

**Protocol**: WebSocket (ws:// or wss://)  
**Message Format**: JSON (session start) + Binary frames (audio)  
**Audio Format**: Raw PCM (16kHz, 16-bit, mono) with UUID header

---

## Connection Flow

```mermaid
sequenceDiagram
    participant App
    participant Backend
    
    App->>Backend: WebSocket Connect (ws://host:port/ws/stt)
    Backend->>App: Connection Established
    App->>Backend: start_session (JSON)
    Backend->>App: session_started (JSON)
    
    loop Audio Streaming
        App->>Backend: Binary Frame [UUID + audio]
        Backend->>App: partial_result (JSON) [optional]
    end
    
    App->>Backend: Binary Frame [all zeros UUID]
    Backend->>App: final_result (JSON)
    
    Note over App,Backend: Session can continue or disconnect
    
    App->>Backend: Disconnect
    Backend->>App: Connection Closed
```

---

## Message Types

### 1. App → Backend Messages

#### start_session
**Purpose**: Initialize a new STT session with configuration  
**When**: Immediately after WebSocket connection established  
**Format**: JSON text frame

```json
{
  "type": "start_session",
  "session_id": "550e8400-e29b-41d4-a716-446655440000",
  "config": {
    "language": "uk",
    "start_ms": 0
  }
}
```

**Fields**:
- `type`: Always `"start_session"`
- `session_id`: Unique session identifier (UUID)
- `config.language`: Language code (e.g., "uk", "en", null)
- `config.start_ms`: Start timestamp in milliseconds

**Expected Response**: `session_started`

---

#### Audio Binary Frame
**Purpose**: Send audio chunk for transcription  
**When**: During active session, for each audio buffer  
**Format**: Binary frame with UUID header

```
[16 bytes UUID] + [audio data bytes]
```

**Structure**:
- **Header**: 16 bytes (128-bit UUID)
- **Audio Data**: Raw PCM audio (16kHz, 16-bit, mono)

**Special End Signal**: All zeros UUID (16 bytes of 0x00) signals end of session

**Expected Response**: 
- `partial_result` (optional, during streaming)
- `final_result` (after end signal)

---

### 2. Backend → App Messages

#### session_started
**Purpose**: Confirm session initialization  
**When**: After receiving `start_session`

```json
{
  "type": "session_started",
  "session_id": "550e8400-e29b-41d4-a716-446655440000"
}
```

**Fields**:
- `type`: Always `"session_started"`
- `session_id`: Echoed session identifier

**App Action**: Mark session as active, start streaming audio

---

#### partial_result
**Purpose**: Provide intermediate transcription results  
**When**: During audio streaming (optional, backend may skip)

```json
{
  "type": "partial_result",
  "session_id": "550e8400-e29b-41d4-a716-446655440000",
  "audio_id": "123e4567-e89b-12d3-a456-426614174000",
  "text": "привіт як спра"
}
```

**Fields**:
- `type`: Always `"partial_result"`
- `session_id`: Session identifier
- `audio_id`: UUID from binary frame header
- `text`: Partial transcription text

**App Action**: Display as interim result, update UI

---

#### final_result
**Purpose**: Provide final transcription result  
**When**: After receiving end signal (all zeros UUID)

```json
{
  "type": "final_result",
  "session_id": "550e8400-e29b-41d4-a716-446655440000",
  "audio_id": "123e4567-e89b-12d3-a456-426614174000",
  "text": "привіт як справи"
}
```

**Fields**:
- `type`: Always `"final_result"`
- `session_id`: Session identifier
- `audio_id`: Last audio UUID before end signal
- `text`: Final transcription text

**App Action**: Display as final result, save to database

---

#### error
**Purpose**: Report errors during processing  
**When**: Any error occurs (invalid config, processing failure, etc.)

```json
{
  "type": "error",
  "session_id": "550e8400-e29b-41d4-a716-446655440000",
  "audio_id": "123e4567-e89b-12d3-a456-426614174000",
  "error": "Processing error occurred"
}
```

**Fields**:
- `type`: Always `"error"`
- `session_id`: Session identifier
- `audio_id`: Audio UUID (if applicable)
- `error`: Human-readable error description

**App Action**: Display error to user, log, potentially disconnect

---

## Interaction Scenarios

### Scenario 1: Successful Transcription

```
1. App connects to ws://backend:8000/ws/stt
2. App → Backend: start_session {session_id: "abc-123", config: {language: "uk"}}
3. Backend → App: session_started {session_id: "abc-123"}
4. App → Backend: Binary Frame [UUID: "audio-1" + audio data]
5. Backend → App: partial_result {text: "при"}
6. App → Backend: Binary Frame [UUID: "audio-2" + audio data]
7. Backend → App: partial_result {text: "привіт"}
8. App → Backend: Binary Frame [all zeros UUID]
9. Backend → App: final_result {text: "привіт як справи"}
10. App disconnects or continues session
```

---

### Scenario 2: Error Handling

```
1. App connects to ws://backend:8000/ws/stt
2. App → Backend: start_session {session_id: "abc-123", config: {language: "invalid"}}
3. Backend → App: error {error: "Invalid language", session_id: "abc-123"}
4. App displays error and disconnects
```

---

### Scenario 3: Streaming Without Partials

```
1. App connects to ws://backend:8000/ws/stt
2. App → Backend: start_session {session_id: "abc-123", config: {language: "uk"}}
3. Backend → App: session_started {session_id: "abc-123"}
4. App → Backend: Binary Frame [UUID: "audio-1" + audio data]
5. App → Backend: Binary Frame [UUID: "audio-2" + audio data]
6. App → Backend: Binary Frame [all zeros UUID]
7. Backend → App: final_result {text: "привіт як справи"}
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

**Format**: Raw PCM  
**Sample Rate**: 16000 Hz  
**Bit Depth**: 16-bit  
**Channels**: 1 (mono)  
**Encoding**: Signed integer  
**Transport**: Binary WebSocket frame with UUID header

**Binary Frame Structure**:
```
[16 bytes: UUID header] + [N bytes: audio data]
```

**UUID Header Format**:
- Most significant 8 bytes: Big-endian unsigned long
- Least significant 8 bytes: Big-endian unsigned long

**End Session Signal**: 16 bytes of 0x00 (all zeros UUID)

---

## Connection Parameters

**URL Format**: `ws[s]://host:port/ws/stt`  
**Default Port**: 8000  
**Timeout**: 10 seconds for connection  
**Keepalive**: Recommended (ping/pong)  
**Reconnect**: Exponential backoff on failure

---

## Best Practices

### App Side
1. **UUID Generation**: Use proper UUID for each audio chunk
2. **End Signal**: Send all zeros UUID to signal completion
3. **Error Handling**: Always handle `error` messages
4. **Timeouts**: Implement timeout for responses
5. **Reconnection**: Use exponential backoff
6. **Audio Format**: Ensure 16kHz, 16-bit, mono PCM

### Backend Side
1. **Session Management**: Clean up expired sessions
2. **Partial Results**: Send if available, but optional
3. **Error Messages**: Always include descriptive error
4. **UUID Tracking**: Track audio_id for debugging
5. **Rate Limiting**: Protect against abuse
6. **Logging**: Log all sessions and audio chunks
