import os
import json
import tempfile
from typing import Optional, Dict, Any

from fastapi import FastAPI, WebSocket, WebSocketDisconnect
from fastapi.middleware.cors import CORSMiddleware
from fastapi.responses import JSONResponse, HTMLResponse
from faster_whisper import WhisperModel

from .websocket_session import SessionManager, session_manager
from .message_handlers import MessageRouter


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

class ServiceStatus:
    INITIALIZING = "INITIALIZING"
    LOADING_MODEL = "LOADING_MODEL"
    READY = "READY"
    ERROR = "ERROR"

# Service state
current_status = ServiceStatus.INITIALIZING
status_details: Dict[str, Any] = {}

# Whisper model (loaded on startup)
model: Optional[WhisperModel] = None

# Message router
message_router: Optional[MessageRouter] = None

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
    global model, message_router, current_status, status_details
    
    current_status = ServiceStatus.LOADING_MODEL
    print(f"[STARTUP] Status changed to: {current_status}")
    
    try:
        print(f"[STARTUP] Loading Whisper model: {Config.WHISPER_MODEL}")
        print(f"[STARTUP] Device: {Config.WHISPER_DEVICE}")
        print(f"[STARTUP] Compute type: {Config.WHISPER_COMPUTE_TYPE}")
        
        model = WhisperModel(
            Config.WHISPER_MODEL,
            device=Config.WHISPER_DEVICE,
            compute_type=Config.WHISPER_COMPUTE_TYPE,
        )
        
        # Initialize message router
        message_router = MessageRouter(model)
        
        # Start session manager cleanup task
        await session_manager.start_cleanup_task()
        
        current_status = ServiceStatus.READY
        status_details = {
            "model": Config.WHISPER_MODEL,
            "device": Config.WHISPER_DEVICE,
            "compute_type": Config.WHISPER_COMPUTE_TYPE
        }
        
        print("[STARTUP] Whisper model loaded successfully")
        print("[STARTUP] Session manager started")
        print(f"[STARTUP] Status changed to: {current_status}")
        
    except Exception as e:
        current_status = ServiceStatus.ERROR
        status_details = {"error": str(e)}
        print(f"[STARTUP] Failed to load model: {e}")
        print(f"[STARTUP] Status changed to: {current_status}")
        raise


# ============================================================================
# API ENDPOINTS
# ============================================================================

@app.get("/health")
async def health_check():
    """Health check endpoint"""
    return {
        "status": current_status, 
        "details": status_details,
        "websocket_only": True,
        "model_loaded": model is not None
    }


@app.get("/dashboard", response_class=HTMLResponse)
async def dashboard():
    """Serve the status dashboard"""
    try:
        # Try to find the file in different possible locations
        possible_paths = [
            "app/static/status.html",      # When running from backend/
            "backend/app/static/status.html", # When running from root
            "/app/app/static/status.html",  # Docker absolute path attempt 1
            "static/status.html"           # Inside app directory
        ]
        
        for path in possible_paths:
            if os.path.exists(path):
                with open(path, "r", encoding="utf-8") as f:
                    return f.read()
                    
        # Fallback if file not found
        return """
        <html><body><h1>Dashboard Error</h1><p>status.html not found</p></body></html>
        """
    except Exception as e:
        return f"<html><body><h1>Error</h1><p>{str(e)}</p></body></html>"


@app.on_event("shutdown")
async def shutdown():
    """Cleanup on shutdown"""
    await session_manager.shutdown_all()
    print("[SHUTDOWN] Session manager shutdown complete")


# ============================================================================
# WEBSOCKET HANDLERS
# ============================================================================

@app.websocket("/ws/stt")
async def websocket_stt(websocket: WebSocket):
    """Enhanced WebSocket endpoint for real-time speech-to-text"""
    
    # Accept connection
    await websocket.accept()
    
    # Create session
    session = session_manager.create_session(websocket)
    
    try:
        # Handle messages
        while session.is_active:
            try:
                # Receive message
                message = await websocket.receive_json()
                session.update_activity()
                
                # Route message
                if message_router:
                    response = await message_router.route_message(session, message)
                    
                    # Send response if any
                    if response:
                        await session.send_message(response["type"], 
                                                {k: v for k, v in response.items() if k != "type"})
                else:
                    await session.send_error("Server establishing connection, please wait...")
                
            except WebSocketDisconnect:
                print(f"[WS] Client disconnected from session {session.session_id}")
                break
            except json.JSONDecodeError as e:
                await session.send_error(f"Invalid JSON: {str(e)}")
            except Exception as e:
                print(f"[WS] Error in session {session.session_id}: {e}")
                await session.send_error(f"Server error: {str(e)}")
                
    except Exception as e:
        print(f"[WS] Critical error in session {session.session_id}: {e}")
    finally:
        # Cleanup session
        session_manager.remove_session(session.session_id)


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
        
        if model is None:
             raise Exception("Model not loaded")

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
