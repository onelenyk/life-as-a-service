import os
import json
import tempfile
from typing import Optional, Dict, Any

from fastapi import FastAPI, WebSocket, WebSocketDisconnect
from fastapi.middleware.cors import CORSMiddleware
from fastapi.responses import JSONResponse
from faster_whisper import WhisperModel


# ============================================================================
# CONFIGURATION
# ============================================================================

class Config:
    """Application configuration"""
    WHISPER_MODEL = os.getenv("WHISPER_MODEL", "base")
    WHISPER_DEVICE = os.getenv("WHISPER_DEVICE", "cpu")
    WHISPER_COMPUTE_TYPE = os.getenv("WHISPER_COMPUTE_TYPE", "int8")


# ============================================================================
# GLOBAL VARIABLES
# ============================================================================

# Whisper model (loaded on startup)
model: Optional[WhisperModel] = None

# FastAPI app
app = FastAPI(
    title="LAAS STT Backend", 
    version="0.1.0",
    description="WebSocket-only Speech-to-Text API"
)

# ============================================================================
# MIDDLEWARE
# ============================================================================

app.add_middleware(
    CORSMiddleware,
    allow_origins=["*"],
    allow_credentials=True,
    allow_methods=["*"],
    allow_headers=["*"],
)


# ============================================================================
# LIFECYCLE EVENTS
# ============================================================================

@app.on_event("startup")
async def load_model():
    """Load Whisper model on startup"""
    global model
    try:
        print(f"[STARTUP] Loading Whisper model: {Config.WHISPER_MODEL}")
        print(f"[STARTUP] Device: {Config.WHISPER_DEVICE}")
        print(f"[STARTUP] Compute type: {Config.WHISPER_COMPUTE_TYPE}")
        
        model = WhisperModel(
            Config.WHISPER_MODEL,
            device=Config.WHISPER_DEVICE,
            compute_type=Config.WHISPER_COMPUTE_TYPE,
        )
        print("[STARTUP] Whisper model loaded successfully")
    except Exception as e:
        print(f"[STARTUP] Failed to load model: {e}")
        raise


# ============================================================================
# API ENDPOINTS
# ============================================================================

@app.get("/health")
async def health_check():
    """Health check endpoint"""
    return {
        "status": "ok", 
        "model": Config.WHISPER_MODEL, 
        "websocket_only": True,
        "model_loaded": model is not None
    }


# ============================================================================
# WEBSOCKET HANDLERS
# ============================================================================

@app.websocket("/ws/stt")
async def websocket_stt(websocket: WebSocket):
    """WebSocket endpoint for real-time speech-to-text"""
    
    # Initialize connection
    await initialize_websocket(websocket)
    
    try:
        # Process the transcription request
        result = await process_transcription_request(websocket)
        
        # Send result and close
        await send_transcription_result(websocket, result)
        
    except WebSocketDisconnect:
        print("[WS] Client disconnected early")
        return
    except Exception as e:
        print(f"[WS] Error: {e}")
        await send_error_result(websocket, e)


# ============================================================================
# WEBSOCKET HELPER FUNCTIONS
# ============================================================================

async def initialize_websocket(websocket: WebSocket):
    """Initialize WebSocket connection"""
    print("[WS] New connection incoming")
    await websocket.accept()
    print("[WS] Connection accepted")


async def receive_metadata(websocket: WebSocket) -> Dict[str, Any]:
    """Receive and parse metadata from client"""
    print("[WS] Waiting for metadata...")
    
    try:
        first_message = await websocket.receive()
        print(f"[WS] Received message type: {list(first_message.keys())}")
        
        metadata = {}
        if "text" in first_message and first_message["text"]:
            metadata = json.loads(first_message["text"])
            print(f"[WS] Parsed metadata: {metadata}")
        
        # Extract metadata with defaults
        return {
            "language": metadata.get("language", None),
            "segment_id": metadata.get("segment_id", ""),
            "start_ms": int(metadata.get("start_ms", 0))
        }
        
    except json.JSONDecodeError as e:
        print(f"[WS] Failed to parse metadata: {e}")
        return {"language": None, "segment_id": "", "start_ms": 0}


async def receive_audio_data(websocket: WebSocket) -> bytes:
    """Receive audio data from WebSocket"""
    print("[WS] Receiving audio data...")
    
    audio_data = b""
    bytes_received = 0
    
    while True:
        try:
            message = await websocket.receive()
            
            # Check for disconnect
            if "type" in message and message["type"] == "websocket.disconnect":
                print("[WS] Got disconnect signal")
                break
            
            # Get binary data
            data = message.get("bytes")
            if data is None:
                continue
            
            # Empty frame signals end of audio
            if len(data) == 0:
                print("[WS] Received end-of-audio marker")
                break
            
            # Accumulate audio data
            audio_data += data
            bytes_received += len(data)
            
        except WebSocketDisconnect:
            print("[WS] Client disconnected")
            break
    
    print(f"[WS] Finished receiving audio: {bytes_received} bytes")
    return audio_data


async def process_transcription_request(websocket: WebSocket) -> Dict[str, Any]:
    """Process the complete transcription request"""
    
    # Receive metadata
    metadata = await receive_metadata(websocket)
    language = metadata["language"]
    segment_id = metadata["segment_id"]
    start_ms = metadata["start_ms"]
    
    print(f"[WS] Processing: language={language}, segment_id={segment_id}, start_ms={start_ms}")
    
    # Receive audio data
    audio_data = await receive_audio_data(websocket)
    
    # Process transcription
    if len(audio_data) > 0:
        return await transcribe_audio(audio_data, metadata)
    else:
        return create_no_audio_result(metadata)


async def transcribe_audio(audio_data: bytes, metadata: Dict[str, Any]) -> Dict[str, Any]:
    """Transcribe audio data using Whisper model"""
    
    # Save to temporary file
    with tempfile.NamedTemporaryFile(suffix=".wav", delete=False) as tmp:
        tmp_path = tmp.name
        tmp.write(audio_data)
    
    try:
        print("[WS] Starting transcription...")
        
        # Transcribe with Whisper
        segments, info = model.transcribe(
            tmp_path,
            language=metadata["language"],
            task="transcribe",
            beam_size=5,
            best_of=5,
        )
        
        print("[WS] Transcription completed")
        
        # Format results
        text_parts = []
        seg_list = []
        
        for seg in segments:
            seg_list.append({
                "id": seg.id,
                "start": seg.start,
                "end": seg.end,
                "text": seg.text,
            })
            text_parts.append(seg.text)
        
        full_text = " ".join(part.strip() for part in text_parts).strip()
        
        return {
            "segment_id": metadata["segment_id"],
            "start_ms": metadata["start_ms"],
            "language": info.language,
            "language_probability": info.language_probability,
            "text": full_text,
            "segments": seg_list,
            "bytes_received": len(audio_data),
            "mock": False
        }
        
    finally:
        # Always clean up temp file
        os.remove(tmp_path)
        print("[WS] Cleaned up temp file")


def create_no_audio_result(metadata: Dict[str, Any]) -> Dict[str, Any]:
    """Create result for when no audio data is received"""
    return {
        "segment_id": metadata["segment_id"],
        "start_ms": metadata["start_ms"],
        "language": metadata["language"] or "en",
        "language_probability": 0.0,
        "text": "",
        "segments": [],
        "bytes_received": 0,
        "error": "No audio data received"
    }


async def send_transcription_result(websocket: WebSocket, result: Dict[str, Any]):
    """Send transcription result to client"""
    print(f"[WS] Sending result: {result['text'][:100]}...")
    await websocket.send_json(result)
    await websocket.close()
    print("[WS] WebSocket closed after sending result")


async def send_error_result(websocket: WebSocket, error: Exception):
    """Send error result to client"""
    import traceback
    traceback.print_exc()
    
    error_result = {
        "segment_id": "",
        "start_ms": 0,
        "error": str(error),
        "mock": False
    }
    
    await websocket.send_json(error_result)
    await websocket.close()


# ============================================================================
# MAIN EXECUTION
# ============================================================================

if __name__ == "__main__":
    import uvicorn
    uvicorn.run(
        "main:app",
        host="0.0.0.0",
        port=8000,
        reload=True
    )
