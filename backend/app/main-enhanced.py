import os
import logging
from contextlib import asynccontextmanager
from fastapi import FastAPI, File, UploadFile, Form, WebSocket, WebSocketDisconnect
from fastapi.middleware.cors import CORSMiddleware
from fastapi.responses import JSONResponse
from fastapi.exceptions import RequestValidationError
from starlette.exceptions import HTTPException as StarletteHTTPException

# Configuration
from .config import get_settings

settings = get_settings()

# Configure logging
logging.basicConfig(
    level=getattr(logging, settings.log_level),
    format="%(asctime)s - %(name)s - %(levelname)s - %(message)s"
)
logger = logging.getLogger(__name__)

# Global variables
model = None

@asynccontextmanager
async def lifespan(app: FastAPI):
    """Application lifespan events"""
    # Startup
    logger.info(f"Starting {settings.app_name} v{settings.app_version}")
    logger.info(f"Whisper model: {settings.whisper_model}")
    logger.info(f"Device: {settings.whisper_device}")
    
    try:
        # Try to load Whisper model
        from faster_whisper import WhisperModel
        global model
        model = WhisperModel(
            settings.whisper_model,
            device=settings.whisper_device,
            compute_type=settings.whisper_compute_type,
        )
        logger.info("Whisper model loaded successfully")
    except ImportError as e:
        logger.warning(f"Whisper model not available: {e}")
        logger.info("Running in mock mode")
    except Exception as e:
        logger.error(f"Failed to load Whisper model: {e}")
        raise
    
    yield
    
    # Shutdown
    logger.info("Shutting down application")

# Create FastAPI app with proper configuration
app = FastAPI(
    title=settings.app_name,
    version=settings.app_version,
    description="Speech-to-Text API with Whisper model",
    lifespan=lifespan
)

# Add CORS middleware with settings
app.add_middleware(
    CORSMiddleware,
    allow_origins=settings.cors_origins_list,
    allow_credentials=settings.cors_allow_credentials,
    allow_methods=settings.cors_allow_methods.split(","),
    allow_headers=settings.cors_allow_headers.split(","),
)

# Exception handlers
@app.exception_handler(RequestValidationError)
async def validation_exception_handler(request, exc):
    logger.warning(f"Validation error: {exc}")
    return JSONResponse(
        status_code=422,
        content={"detail": "Validation failed", "errors": exc.errors()}
    )

@app.exception_handler(StarletteHTTPException)
async def http_exception_handler(request, exc):
    logger.warning(f"HTTP error: {exc.status_code} - {exc.detail}")
    return JSONResponse(
        status_code=exc.status_code,
        content={"detail": exc.detail}
    )

@app.exception_handler(Exception)
async def general_exception_handler(request, exc):
    logger.error(f"Unexpected error: {exc}")
    return JSONResponse(
        status_code=500,
        content={"detail": "Internal server error"}
    )


# API Endpoints

@app.get("/")
async def root():
    """Root endpoint"""
    return {
        "message": f"Welcome to {settings.app_name}",
        "version": settings.app_version,
        "status": "running"
    }

@app.get("/health")
async def health():
    """Health check endpoint"""
    health_status = {
        "status": "healthy",
        "app_name": settings.app_name,
        "version": settings.app_version,
        "whisper_model": settings.whisper_model,
        "whisper_device": settings.whisper_device,
        "model_loaded": model is not None
    }
    return health_status

@app.get("/config")
async def get_config():
    """Get current configuration (for debugging)"""
    if settings.debug:
        return {
            "whisper_model": settings.whisper_model,
            "whisper_device": settings.whisper_device,
            "whisper_compute_type": settings.whisper_compute_type,
            "max_file_size": settings.max_file_size,
            "allowed_formats": settings.audio_formats_list,
            "cors_origins": settings.cors_origins_list,
            "log_level": settings.log_level,
            "debug": settings.debug
        }
    else:
        return {"detail": "Configuration not available in production"}

@app.post("/stt")
async def transcribe(
    audio: UploadFile = File(...),
    language: str = Form(None),  # None for auto-detect
    segment_id: str = Form(""),
    start_ms: int = Form(0),
):
    """Speech-to-text transcription endpoint"""
    logger.info(f"STT request: language={language}, segment_id={segment_id}, start_ms={start_ms}")
    
    try:
        # Validate file size
        if audio.size and audio.size > settings.max_file_size_bytes:
            raise ValueError(f"File too large. Max size: {settings.max_file_size}")
        
        # Validate file type
        if audio.content_type and not audio.content_type.startswith('audio/'):
            raise ValueError(f"Invalid file type: {audio.content_type}")
        
        # Save to temp file (faster-whisper works with file paths)
        import tempfile
        with tempfile.NamedTemporaryFile(suffix=".wav", delete=False) as tmp:
            tmp_path = tmp.name
            logger.info(f"Created temp file: {tmp_path}")
            while chunk := await audio.read(8192):
                tmp.write(chunk)
        logger.info(f"Wrote audio to temp file")

        if model is None:
            # Mock transcription
            logger.info("Using mock transcription")
            result = {
                "segment_id": segment_id,
                "start_ms": start_ms,
                "language": language or "en",
                "language_probability": 1.0,
                "text": "Mock transcription: Audio received successfully",
                "segments": [
                    {
                        "id": 0,
                        "start": 0.0,
                        "end": 1.0,
                        "text": "Mock transcription: Audio received successfully"
                    }
                ],
                "mock": True
            }
        else:
            # Real transcription with Whisper
            logger.info("Starting transcription...")
            segments, info = model.transcribe(
                tmp_path,
                language=language if language != "" else None,
                task="transcribe",
                beam_size=5,
                best_of=5,
            )
            logger.info("Transcription completed")

            text_parts = []
            seg_list = []
            for seg in segments:
                seg_list.append(
                    {
                        "id": seg.id,
                        "start": seg.start,
                        "end": seg.end,
                        "text": seg.text,
                    }
                )
                text_parts.append(seg.text)

            full_text = " ".join(part.strip() for part in text_parts).strip()

            result = {
                "segment_id": segment_id,
                "start_ms": start_ms,
                "language": info.language,
                "language_probability": info.language_probability,
                "text": full_text,
                "segments": seg_list,
                "mock": False
            }
        
        logger.info(f"Transcription completed: {result['text'][:100]}...")
        return JSONResponse(content=result)
        
    except ValueError as e:
        logger.warning(f"Validation error: {e}")
        return JSONResponse(
            content={
                "segment_id": segment_id,
                "start_ms": start_ms,
                "error": str(e),
            },
            status_code=400,
        )
    except Exception as e:
        logger.error(f"Transcription error: {e}")
        import traceback
        traceback.print_exc()
        return JSONResponse(
            content={
                "segment_id": segment_id,
                "start_ms": start_ms,
                "error": str(e),
            },
            status_code=500,
        )
    finally:
        # Clean up temp file
        if "tmp_path" in locals():
            os.remove(tmp_path)
            logger.info("Cleaned up temp file")


@app.websocket("/ws/stt")
async def websocket_stt(websocket: WebSocket):
    """WebSocket endpoint for real-time speech-to-text"""
    logger.info("WebSocket connection incoming")
    await websocket.accept()
    logger.info("WebSocket connection accepted")
    
    try:
        # Receive metadata
        first_message = await websocket.receive()
        import json
        metadata = {}
        if "text" in first_message and first_message["text"]:
            try:
                metadata = json.loads(first_message["text"])
                logger.info(f"Received metadata: {metadata}")
            except Exception as e:
                logger.warning(f"Failed to parse metadata: {e}")
        
        language = metadata.get("language", None)
        segment_id = metadata.get("segment_id", "")
        start_ms = int(metadata.get("start_ms", 0))
        
        # Receive audio data
        audio_data = b""
        bytes_received = 0
        
        while True:
            try:
                message = await websocket.receive()
                if "type" in message and message["type"] == "websocket.disconnect":
                    logger.info("WebSocket disconnect signal")
                    break
                
                data = message.get("bytes")
                if data is None:
                    continue
                
                if len(data) == 0:
                    logger.info("End of audio marker received")
                    break
                
                audio_data += data
                bytes_received += len(data)
                
            except WebSocketDisconnect:
                logger.info("WebSocket client disconnected")
                break
        
        logger.info(f"Received {bytes_received} bytes of audio data")
        
        # Process transcription
        if model is None:
            # Mock transcription
            result = {
                "segment_id": segment_id,
                "start_ms": start_ms,
                "language": language or "en",
                "language_probability": 1.0,
                "text": "Mock transcription: Audio received successfully",
                "segments": [
                    {
                        "id": 0,
                        "start": 0.0,
                        "end": 1.0,
                        "text": "Mock transcription: Audio received successfully"
                    }
                ],
                "mock": True
            }
        else:
            # Real transcription with Whisper
            import tempfile
            with tempfile.NamedTemporaryFile(suffix=".wav", delete=False) as tmp:
                tmp_path = tmp.name
                tmp.write(audio_data)
            
            try:
                logger.info("Starting WebSocket transcription...")
                segments, info = model.transcribe(
                    tmp_path,
                    language=language,
                    task="transcribe",
                    beam_size=5,
                    best_of=5,
                )
                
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
                
                result = {
                    "segment_id": segment_id,
                    "start_ms": start_ms,
                    "language": info.language,
                    "language_probability": info.language_probability,
                    "text": full_text,
                    "segments": seg_list,
                    "mock": False
                }
            finally:
                os.remove(tmp_path)
        
        # Send result
        await websocket.send_json(result)
        await websocket.close()
        logger.info("WebSocket transcription completed")
        
    except WebSocketDisconnect:
        logger.info("WebSocket client disconnected early")
        return
    except Exception as e:
        logger.error(f"WebSocket error: {e}")
        import traceback
        traceback.print_exc()
        await websocket.send_json({"error": str(e)})
        await websocket.close()

if __name__ == "__main__":
    import uvicorn
    uvicorn.run(
        "main:app",
        host=settings.host,
        port=settings.port,
        reload=settings.reload,
        log_level=settings.log_level.lower(),
        workers=1 if settings.reload else settings.workers
    )
