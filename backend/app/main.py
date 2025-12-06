import os
import json
import asyncio
import io
import numpy as np
from typing import Optional, Dict, Any, AsyncGenerator

from fastapi import FastAPI, WebSocket, WebSocketDisconnect
from fastapi.middleware.cors import CORSMiddleware
from fastapi.responses import JSONResponse, HTMLResponse
from faster_whisper import WhisperModel

from .websocket_session import SessionManager, session_manager
from .message_handlers import MessageRouter
from .discovery import get_ip_address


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
    global model, message_router, current_status, status_details, advertiser
    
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
        "model_loaded": model is not None,
        "streaming_enabled": True
    }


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
    
    # Accept connection
    await websocket.accept()
    
    # We will manually handle the connection flow here for simpler streaming control
    # instead of using SessionManager logic which was designed for request-response
    
    try:
        await process_transcription_request(websocket)
                
    except WebSocketDisconnect:
        print("[WS] Client disconnected")
    except Exception as e:
        print(f"[WS] Critical error: {e}")
        try:
            await websocket.close()
        except:
            pass


# ============================================================================
# WEBSOCKET HELPER FUNCTIONS
# ============================================================================

async def receive_metadata(websocket: WebSocket) -> Dict[str, Any]:
    """Receive and parse metadata from client"""
    print("[WS] Waiting for metadata...")
    
    try:
        first_message = await websocket.receive()
        
        metadata = {}
        # Parse based on frame type
        if "text" in first_message and first_message["text"]:
            try:
                msg_json = json.loads(first_message["text"])
                # Could be standard metadata or just wrapped in 'text'
                if isinstance(msg_json, dict):
                   # Check if it's our standard wrapper protocol
                   if msg_json.get("type") == "start_session":
                       # Extract config from session start
                       config = msg_json.get("config", {})
                       metadata["language"] = config.get("language")
                       # FIX: Kotlin uses @SerialName("session_id")
                       metadata["segment_id"] = msg_json.get("session_id") or msg_json.get("sessionId")
                   else:
                       metadata = msg_json
            except:
                pass
        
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


async def receive_audio_chunks(websocket: WebSocket) -> AsyncGenerator[bytes, None]:
    """Receive audio chunks from WebSocket iterator"""
    print("[WS] Ready to receive audio chunks...")
    chunks_count = 0
    
    try:
        while True:
            try:
                message = await websocket.receive()
                
                # Check for disconnect
                if "type" in message and message["type"] == "websocket.disconnect":
                    print("[WS] Got disconnect signal")
                    break
                
                # Handle text frames (likely Base64 encoded JSON)
                if "text" in message:
                    try:
                        data_json = json.loads(message["text"])
                        msg_type = data_json.get("type")
                        
                        # DEBUG LOG for first few chunks and occasionally
                        chunks_count += 1
                        if chunks_count <= 5 or chunks_count % 50 == 0:
                            print(f"[WS] Chunk #{chunks_count} received. Type: {msg_type}")
                        
                        if msg_type == "audio_data":
                            # Extract Base64 audio
                            import base64
                            b64_audio = data_json.get("audio")
                            if b64_audio:
                                audio = base64.b64decode(b64_audio)
                                yield audio
                                
                            # Check if final
                            if data_json.get("isFinal"):
                                print("[WS] Received isFinal flag")
                                break
                                
                        elif msg_type == "end_session":
                            print("[WS] Received end_session")
                            break
                            
                    except Exception as e:
                        print(f"[WS] Failed to parse text frame: {e}")
                        continue

                # Handle binary frames (if any)
                if "bytes" in message:
                    print(f"[WS] Received binary frame")
                    data = message.get("bytes")
                    if data:
                        yield data
                        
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
    
    try:
        async for chunk in receive_audio_chunks(websocket):
            if not chunk:
                continue
                
            audio_buffer.write(chunk)
            total_received += len(chunk)
            
            # Check if we should transcribe partial
            current_size = audio_buffer.tell()
            if current_size - last_transcribed_size > Config.TRANSCRIPTION_INTERVAL_BYTES:
                # Transcribe accumulated audio
                await transcribe_partial(websocket, audio_buffer.getvalue(), language, session_id)
                last_transcribed_size = current_size
    
        # Final transcription at the end
        final_audio = audio_buffer.getvalue()
        if len(final_audio) > 0:
            await transcribe_final(websocket, final_audio, language, session_id)
            
    except Exception as e:
        print(f"[WS] Streaming error: {e}")
        await websocket.send_json({
            "type": "error",
            "session_id": session_id,
            "error": str(e)
        })

async def transcribe_partial(websocket: WebSocket, audio_data: bytes, language: str, session_id: str):
    """Perform partial transcription"""
    if model is None:
        return

    # Convert raw bytes (Int16) to float32 array for Whisper
    # This expects 16kHz, 16-bit mono audio (which Android sends)
    try:
        audio_np = np.frombuffer(audio_data, dtype=np.int16).flatten().astype(np.float32) / 32768.0
        
        segments, _ = model.transcribe(
            audio_np,
            language=language,
            task="transcribe",
            beam_size=1, # Faster for partial
            best_of=1
        )
        
        text_parts = [segment.text for segment in segments]
        full_text = " ".join(part.strip() for part in text_parts).strip()
        
        # Only send if text changed (optional optimization, but good for logs)
        if full_text:
            print(f"[WS] Partial: {full_text}")
            await websocket.send_json({
                "type": "partial_result",
                "session_id": session_id,
                "text": full_text
            })
            
    except Exception as e:
        print(f"[WS] Partial transcription error: {e}")

async def transcribe_final(websocket: WebSocket, audio_data: bytes, language: str, session_id: str):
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
