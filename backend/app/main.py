import os
import sys
import json
import asyncio
import io
import logging
import numpy as np
import wave
import uuid
from datetime import datetime
from typing import Optional, Dict, Any, AsyncGenerator, Tuple

from fastapi import FastAPI, WebSocket, WebSocketDisconnect, File, UploadFile, Form, HTTPException, Request
from fastapi.middleware.cors import CORSMiddleware
from fastapi.responses import JSONResponse, HTMLResponse
from faster_whisper import WhisperModel

from .websocket_session import SessionManager, session_manager
from .message_handlers import MessageRouter
from .discovery import get_ip_address
from .logger import logger, RequestLogger, setup_logger


# ============================================================================
# CONFIGURATION
# ============================================================================

class Config:
    """Application configuration"""
    WHISPER_MODEL = os.getenv("WHISPER_MODEL", "base")
    WHISPER_DEVICE = os.getenv("WHISPER_DEVICE", "cpu")
    WHISPER_COMPUTE_TYPE = os.getenv("WHISPER_COMPUTE_TYPE", "int8")
    TRANSCRIPTION_INTERVAL_BYTES = 32000 # ~1 second of 16kHz 16-bit mono audio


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

# Configure root logger
root_logger = setup_logger("laas", logging.INFO)
logger = setup_logger(__name__)

# Log unhandled exceptions
def handle_exception(exc_type, exc_value, exc_traceback):
    if issubclass(exc_type, KeyboardInterrupt):
        sys.__excepthook__(exc_type, exc_value, exc_traceback)
        return
    logger.critical("Uncaught exception", exc_info=(exc_type, exc_value, exc_traceback))

sys.excepthook = handle_exception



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
    logger.info(f"Status changed to: {current_status}")
    
    try:
        logger.info(f"Loading Whisper model: {Config.WHISPER_MODEL}")
        logger.info(f"Device: {Config.WHISPER_DEVICE}")
        logger.info(f"Compute type: {Config.WHISPER_COMPUTE_TYPE}")
        
        start_time = datetime.now()
        model = WhisperModel(
            Config.WHISPER_MODEL,
            device=Config.WHISPER_DEVICE,
            compute_type=Config.WHISPER_COMPUTE_TYPE,
        )
        load_time = (datetime.now() - start_time).total_seconds()
        logger.info(f"Model loaded in {load_time:.2f} seconds")
        
        # Initialize message router
        message_router = MessageRouter(model)
        logger.debug("Message router initialized")
        
        # Start session manager cleanup task
        await session_manager.start_cleanup_task()
        logger.debug("Session manager cleanup task started")
        

        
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
    status = {
        "status": current_status,
        "details": {
            "model": Config.WHISPER_MODEL,
            "device": Config.WHISPER_DEVICE,
            "compute_type": Config.WHISPER_COMPUTE_TYPE,
        },
        "websocket_only": True,
        "model_loaded": model is not None,
        "streaming_enabled": True
    }
    
    logger.debug(f"Health check: {status}")
    return status


@app.get("/dashboard", response_class=HTMLResponse)
async def dashboard():
    """Serve the status dashboard with QR Code"""
    try:
        ip_address = get_ip_address()
        port = 8000
        ws_url = f"ws://{ip_address}:{port}/ws/stt"
        host_str = f"{ip_address}:{port}"
        
        html_content = f"""
        <!DOCTYPE html>
        <html>
        <head>
            <title>LAAS Dashboard</title>
            <meta name="viewport" content="width=device-width, initial-scale=1">
            <script src="https://cdnjs.cloudflare.com/ajax/libs/qrcodejs/1.0.0/qrcode.min.js"></script>
            <style>
                body {{
                    font-family: 'Segoe UI', Tahoma, Geneva, Verdana, sans-serif;
                    background-color: #121212;
                    color: #ffffff;
                    display: flex;
                    flex-direction: column;
                    align-items: center;
                    justify-content: center;
                    height: 100vh;
                    margin: 0;
                }}
                .card {{
                    background-color: #1e1e1e;
                    border-radius: 12px;
                    padding: 32px;
                    box-shadow: 0 4px 6px rgba(0,0,0,0.3);
                    text-align: center;
                    max-width: 400px;
                    width: 90%;
                }}
                h1 {{ margin-top: 0; color: #4caf50; }}
                .status-badge {{
                    background-color: #2e7d32;
                    color: white;
                    padding: 4px 12px;
                    border-radius: 16px;
                    font-size: 0.9em;
                    display: inline-block;
                    margin-bottom: 20px;
                }}
                #qrcode {{
                    background-color: white;
                    padding: 16px;
                    border-radius: 8px;
                    margin: 20px auto;
                    width: fit-content;
                }}
                .info {{ color: #b0b0b0; margin: 8px 0; }}
                code {{
                    background-color: #333;
                    padding: 4px 8px;
                    border-radius: 4px;
                    font-family: monospace;
                    color: #81c784;
                }}
                .btn {{
                    background-color: #4caf50;
                    color: white;
                    border: none;
                    padding: 10px 20px;
                    border-radius: 4px;
                    cursor: pointer;
                    margin-top: 20px;
                    text-decoration: none;
                    display: inline-block;
                }}
            </style>
        </head>
        <body>
            <div class="card">
                <h1>LAAS Server</h1>
                <div class="status-badge">{current_status}</div>
                
                <div id="qrcode"></div>
                
                <div class="info">Scan to connect</div>
                <div class="info">Host: <code>{host_str}</code></div>
                
                <details style="margin-top: 20px; text-align: left; color: #888;">
                    <summary>Debug Info</summary>
                    <pre>{json.dumps(status_details, indent=2)}</pre>
                </details>
            </div>

            <script>
                new QRCode(document.getElementById("qrcode"), {{
                    text: "{ip_address}:{port}",
                    width: 200,
                    height: 200,
                    colorDark : "#000000",
                    colorLight : "#ffffff",
                    correctLevel : QRCode.CorrectLevel.H
                }});
            </script>
        </body>
        </html>
        """
        return html_content
    except Exception as e:
        return f"<html><body><h1>Error</h1><p>{str(e)}</p></body></html>"


@app.on_event("shutdown")
async def shutdown():
    """Cleanup on shutdown"""
    global advertiser
    if advertiser:
        advertiser.stop()
        print("[SHUTDOWN] mDNS advertiser stopped")
        
    await session_manager.shutdown_all()
    print("[SHUTDOWN] Session manager shutdown complete")


# ============================================================================
# WEBSOCKET HANDLERS
# ============================================================================

@app.websocket("/ws/stt")
async def websocket_stt(websocket: WebSocket):
    """Enhanced WebSocket endpoint for real-time speech-to-text"""
    session_id = str(uuid.uuid4())[:8]
    logger.info(f"[WS {session_id}] New WebSocket connection from {websocket.client}")
    
    try:
        await websocket.accept()
        logger.debug(f"[WS {session_id}] WebSocket connection accepted")
        
        # Step 1: Receive and validate metadata
        metadata = await receive_metadata(websocket, session_id)
        if not metadata:
            logger.warning(f"[WS {session_id}] No metadata received, closing connection")
            return
            
        logger.info(f"[WS {session_id}] Starting transcription for language: {metadata.get('language')}")
        
        # Step 2: Process the streaming request
        await process_transcription_request(websocket, metadata, session_id)
        
        logger.info(f"[WS {session_id}] Transcription completed successfully")
        
    except WebSocketDisconnect as e:
        logger.info(f"[WS {session_id}] Client disconnected: {e}")
    except Exception as e:
        error_msg = f"Error in WebSocket connection: {str(e)}"
        logger.error(f"[WS {session_id}] {error_msg}", exc_info=True)
        try:
            await websocket.send_json({
                "type": "error",
                "session_id": session_id,
                "error": error_msg
            })
        except:
            logger.warning(f"[WS {session_id}] Failed to send error message to client")


# ============================================================================
# WEBSOCKET HELPER FUNCTIONS
# ============================================================================

async def receive_metadata(websocket: WebSocket, session_id: str) -> Optional[Dict[str, Any]]:
    """Receive and parse metadata from client"""
    try:
        logger.debug(f"[WS {session_id}] Waiting for metadata...")
        
        # First message must be a JSON object with metadata
        data = await websocket.receive_text()
        logger.debug(f"[WS {session_id}] Received metadata: {data}")
        
        try:
            metadata = json.loads(data)
            if not isinstance(metadata, dict):
                error_msg = "Metadata must be a JSON object"
                logger.warning(f"[WS {session_id}] {error_msg}")
                await websocket.send_json({
                    "type": "error",
                    "session_id": session_id,
                    "error": error_msg
                })
                return None
                
            # Validate required fields
            if "language" not in metadata:
                error_msg = "Missing required field: language"
                logger.warning(f"[WS {session_id}] {error_msg}")
                await websocket.send_json({
                    "type": "error",
                    "session_id": session_id,
                    "error": error_msg
                })
                return None
                
            # Add default values for optional fields
            metadata.setdefault("segment_id", session_id)
            
            logger.info(f"[WS {session_id}] Starting streaming for language: {metadata['language']}")
            
            await websocket.send_json({
                "type": "session_started",
                "session_id": session_id
            })
            
            return metadata
            
        except json.JSONDecodeError as e:
            error_msg = f"Invalid JSON format for metadata: {str(e)}"
            logger.error(f"[WS {session_id}] {error_msg}")
            await websocket.send_json({
                "type": "error",
                "session_id": session_id,
                "error": "Invalid JSON format for metadata"
            })
            return None
            
    except Exception as e:
        logger.error(f"[WS {session_id}] Error receiving metadata: {str(e)}", exc_info=True)
        return None
        
    except json.JSONDecodeError as e:
        print(f"[WS] Failed to parse metadata: {e}")
        return {"language": None, "segment_id": "", "start_ms": 0}


async def receive_audio_chunks(websocket: WebSocket) -> AsyncGenerator[Tuple[Optional[str], bytes], None]:
    """Receive audio chunks from WebSocket iterator.
    Yields tuples of (audio_id, audio_data).
    audio_id is extracted from binary frame header or None for text frames.
    """
    print("[WS] Ready to receive audio chunks...")
    chunks_count = 0
    current_audio_id = None
    
    try:
        while True:
            try:
                message = await websocket.receive()
                
                # Check for disconnect
                if "type" in message and message["type"] == "websocket.disconnect":
                    print("[WS] Got disconnect signal")
                    break
                
                # Only handle binary frames with UUID header
                # Format: [16 bytes UUID] + [audio data]
                # Special case: UUID = all zeros means end session
                if "bytes" in message:
                    data = message.get("bytes")
                    if data and len(data) > 16:
                        import struct
                        most_sig = struct.unpack('>q', data[:8])[0]
                        least_sig = struct.unpack('>q', data[8:16])[0]
                        
                        # Check for end session signal (all zeros UUID)
                        if most_sig == 0 and least_sig == 0:
                            print("[WS] Received end session signal")
                            break
                        
                        # Format as standard UUID string
                        audio_id_hex = f"{(most_sig & 0xFFFFFFFFFFFFFFFF):016x}{(least_sig & 0xFFFFFFFFFFFFFFFF):016x}"
                        current_audio_id = f"{audio_id_hex[:8]}-{audio_id_hex[8:12]}-{audio_id_hex[12:16]}-{audio_id_hex[16:20]}-{audio_id_hex[20:]}"
                        
                        audio_data = data[16:]
                        chunks_count += 1
                        if chunks_count <= 3 or chunks_count % 100 == 0:
                            print(f"[WS] Binary chunk #{chunks_count}, audioId={current_audio_id}, size={len(audio_data)}")
                        
                        yield (current_audio_id, audio_data)
                        
            except WebSocketDisconnect:
                print("[WS] WebSocket disconnected exception")
                break
                
    except Exception as e:
        print(f"[WS] Error receiving chunks: {e}")


async def process_transcription_request(websocket: WebSocket):
    """Process the streaming transcription request"""
    
    # Receive metadata
    metadata = await receive_metadata(websocket)
    language = metadata.get("language", "uk") # Default to Ukrainian
    session_id = metadata.get("segment_id", "unknown")
    
    print(f"[WS] Starting streaming for language: {language}")
    
    # Send session started
    await websocket.send_json({
        "type": "session_started",
        "session_id": session_id
    })
    
    # Buffer for accumulating audio
    audio_buffer = io.BytesIO()
    last_transcribed_size = 0
    total_received = 0
    current_audio_id = None  # Track audioId from binary frames
    
    try:
        async for (audio_id, chunk) in receive_audio_chunks(websocket):
            if not chunk:
                continue
            
            # Update current audio_id if provided
            if audio_id:
                current_audio_id = audio_id
                
            audio_buffer.write(chunk)
            total_received += len(chunk)
            
            # Check if we should transcribe partial
            current_size = audio_buffer.tell()
            if current_size - last_transcribed_size > Config.TRANSCRIPTION_INTERVAL_BYTES:
                # Transcribe accumulated audio
                await transcribe_partial(websocket, audio_buffer.getvalue(), language, session_id, current_audio_id)
                last_transcribed_size = current_size
    
        # Final transcription at the end
        final_audio = audio_buffer.getvalue()
        if len(final_audio) > 0:
            await transcribe_final(websocket, final_audio, language, session_id, current_audio_id)
            
    except Exception as e:
        print(f"[WS] Streaming error: {e}")
        await websocket.send_json({
            "type": "error",
            "session_id": session_id,
            "audio_id": current_audio_id,
            "error": str(e)
        })

async def transcribe_partial(websocket: WebSocket, audio_data: bytes, language: str, session_id: str, audio_id: Optional[str] = None):
    """Perform partial transcription"""
    if model is None:
        logger.error(f"[WS {session_id}] Model not loaded")
        return

    try:
        # Log audio stats
        audio_duration = len(audio_data) / (16000 * 2)  # 16kHz, 16-bit = 2 bytes
        logger.debug(f"[WS {session_id}] Transcribing {len(audio_data)} bytes (~{audio_duration:.2f}s) of audio")
        
        # Convert raw bytes (Int16) to float32 array for Whisper
        start_time = datetime.now()
        audio_np = np.frombuffer(audio_data, dtype=np.int16).flatten().astype(np.float32) / 32768.0
        
        # Perform transcription
        segments, _ = model.transcribe(
            audio_np,
            language=language,
            task="transcribe",
            beam_size=1,  # Faster for partial
            best_of=1
        )
        
        # Process results
        text_parts = [segment.text for segment in segments]
        full_text = " ".join(part.strip() for part in text_parts).strip()
        
        process_time = (datetime.now() - start_time).total_seconds() * 1000
        
        # Only send if we have text
        if full_text:
            logger.info(f"[WS {session_id}] Partial ({process_time:.0f}ms): {full_text}")
            
            try:
                await websocket.send_json({
                    "type": "partial_result",
                    "session_id": session_id,
                    "audio_id": audio_id,
                    "text": full_text,
                    "processing_time_ms": process_time
                })
            except Exception as e:
                logger.error(f"[WS {session_id}] Failed to send partial result: {str(e)}")
                raise
        else:
            logger.debug(f"[WS {session_id}] No speech detected in audio chunk")
            
    except Exception as e:
        error_msg = f"Partial transcription error: {str(e)}"
        logger.error(f"[WS {session_id}] {error_msg}", exc_info=True)
        
        try:
            await websocket.send_json({
                "type": "error",
                "session_id": session_id,
                "audio_id": audio_id,
                "error": error_msg
            })
        except:
            logger.warning(f"[WS {session_id}] Failed to send error message to client")

async def transcribe_final(websocket: WebSocket, audio_data: bytes, language: str, session_id: str, audio_id: Optional[str] = None):
    """Perform final transcription"""
    if model is None:
        return

    try:
        audio_np = np.frombuffer(audio_data, dtype=np.int16).flatten().astype(np.float32) / 32768.0
        
        segments, info = model.transcribe(
            audio_np,
            language=language,
            task="transcribe",
            beam_size=5, # Better quality for final
            best_of=5
        )
        
        text_parts = [segment.text for segment in segments]
        full_text = " ".join(part.strip() for part in text_parts).strip()
        
        print(f"[WS] Final: {full_text}")
        await websocket.send_json({
            "type": "final_result",
            "session_id": session_id,
            "audio_id": audio_id,
            "text": full_text
        })
        
    except Exception as e:
         print(f"[WS] Final transcription error: {e}")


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
