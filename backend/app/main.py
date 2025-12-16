import os
import sys
import json
import asyncio
import io
import logging
import subprocess
import tempfile
import numpy as np
import wave
import uuid
from dataclasses import dataclass
from datetime import datetime
from typing import Dict, Any, Optional, Tuple, AsyncGenerator

from fastapi import FastAPI, UploadFile, File, Form, HTTPException, Request, Query
from fastapi.middleware.cors import CORSMiddleware
from fastapi.responses import JSONResponse, HTMLResponse
from faster_whisper import WhisperModel

from .discovery import get_ip_address
from .logger import logger, RequestLogger, setup_logger


# ============================================================================
# CONFIGURATION
# ============================================================================

class Config:
    """Application configuration"""
    WHISPER_MODEL = os.getenv("WHISPER_MODEL", "small")
    WHISPER_DEVICE = os.getenv("WHISPER_DEVICE", "cpu")
    WHISPER_COMPUTE_TYPE = os.getenv("WHISPER_COMPUTE_TYPE", "int8")
    TRANSCRIPTION_INTERVAL_BYTES = 32000 # ~1 second of 16kHz 16-bit mono audio


# Global settings
settings: Dict[str, Any] = {
    "model": Config.WHISPER_MODEL,
    "language": "uk",
    "device": Config.WHISPER_DEVICE,
    "compute_type": Config.WHISPER_COMPUTE_TYPE
}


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

# Job TTL in seconds (10 minutes)
JOB_TTL_SECONDS = 600


# ============================================================================
# AUDIO PROCESSING QUEUE
# ============================================================================

@dataclass
class AudioJob:
    job_id: str
    session_id: str
    audio_id: str
    language: str
    audio_data: bytes
    audio_filename: Optional[str] = None
    audio_content_type: Optional[str] = None
    created_at: datetime
    started_at: Optional[datetime] = None
    finished_at: Optional[datetime] = None
    status: str = "PENDING"  # PENDING / PROCESSING / DONE / ERROR
    error: Optional[str] = None
    result: Optional[dict] = None
    done_event: asyncio.Event = None

    def __post_init__(self):
        if self.done_event is None:
            self.done_event = asyncio.Event()


@dataclass
class Session:
    session_id: str
    status: str = "ACTIVE"
    created_at: Optional[datetime] = None
    finished_at: Optional[datetime] = None

    def __post_init__(self):
        if self.created_at is None:
            self.created_at = datetime.now()


# Global queue and job map
job_queue: asyncio.Queue[AudioJob] = asyncio.Queue()
jobs_by_id: Dict[str, AudioJob] = {}
sessions_by_id: Dict[str, Session] = {}


async def audio_worker():
    """Background worker to process audio jobs sequentially."""
    logger.info("Audio worker started - waiting for jobs")
    while True:
        logger.debug("Audio worker waiting for job from queue")
        job = await job_queue.get()
        logger.info(f"Audio worker received job {job.job_id} for processing")
        job.status = "PROCESSING"
        job.started_at = datetime.now()
        try:
            logger.info(f"Starting processing for job {job.job_id}")
            await process_job(job)
            job.status = "DONE"
            job.done_event.set()
            logger.info(f"Successfully completed job {job.job_id}")
        except Exception as e:
            job.status = "ERROR"
            job.error = str(e)
            job.done_event.set()
            logger.error(f"Failed to process job {job.job_id}: {e}")

        finally:
            job.finished_at = datetime.now()
            job_queue.task_done()
            logger.debug(f"Job {job.job_id} processing finished")


async def process_job(job: AudioJob):
    """Process a single audio job by transcribing it."""
    logger.info(f"Processing job {job.job_id} - calling transcribe_bytes")
    job.result = await transcribe_bytes(
        audio_data=job.audio_data,
        language=job.language,
        filename=job.audio_filename,
        content_type=job.audio_content_type,
    )
    logger.info(f"Job {job.job_id} transcription completed")


def _is_wav_bytes(data: bytes) -> bool:
    return len(data) >= 12 and data[0:4] == b"RIFF" and data[8:12] == b"WAVE"


def _ffmpeg_decode_to_pcm_s16le_16k_mono(audio_data: bytes, filename: Optional[str]) -> bytes:
    suffix = ""
    if filename and "." in filename:
        suffix = os.path.splitext(filename)[1]
    tmp_path = None
    try:
        with tempfile.NamedTemporaryFile(delete=False, suffix=suffix) as tmp:
            tmp.write(audio_data)
            tmp.flush()
            tmp_path = tmp.name

        proc = subprocess.run(
            [
                "ffmpeg",
                "-hide_banner",
                "-loglevel",
                "error",
                "-i",
                tmp_path,
                "-f",
                "s16le",
                "-acodec",
                "pcm_s16le",
                "-ac",
                "1",
                "-ar",
                "16000",
                "pipe:1",
            ],
            capture_output=True,
            check=False,
        )

        if proc.returncode != 0:
            stderr = (proc.stderr or b"").decode("utf-8", errors="replace")
            raise ValueError(f"ffmpeg decode failed (code={proc.returncode}): {stderr.strip()}")

        return proc.stdout
    finally:
        if tmp_path:
            try:
                os.unlink(tmp_path)
            except OSError:
                pass


def _decode_audio_to_pcm_s16le_16k_mono(
    audio_data: bytes,
    filename: Optional[str],
    content_type: Optional[str],
) -> bytes:
    if _is_wav_bytes(audio_data):
        try:
            with wave.open(io.BytesIO(audio_data), "rb") as wf:
                channels = wf.getnchannels()
                sample_rate = wf.getframerate()
                sample_width = wf.getsampwidth()
                comp_type = wf.getcomptype()
                frames = wf.readframes(wf.getnframes())

            if comp_type == "NONE" and sample_width == 2 and channels == 1 and sample_rate == 16000:
                return frames

            return _ffmpeg_decode_to_pcm_s16le_16k_mono(audio_data, filename)
        except wave.Error:
            return _ffmpeg_decode_to_pcm_s16le_16k_mono(audio_data, filename)

    if content_type in {"audio/pcm", "audio/x-pcm", "application/octet-stream"} and len(audio_data) % 2 == 0:
        return audio_data

    return _ffmpeg_decode_to_pcm_s16le_16k_mono(audio_data, filename)


async def transcribe_bytes(audio_data: bytes, language: str, filename: Optional[str] = None, content_type: Optional[str] = None) -> dict:
    """Perform transcription and return result dict"""
    logger.info(f"Starting transcription for {len(audio_data)} bytes of audio in language {language}")

    # Validate audio data
    if len(audio_data) == 0:
        raise ValueError("Audio data is empty")

    if len(audio_data) < 100:  # Minimum reasonable audio size
        raise ValueError(f"Audio data too small: {len(audio_data)} bytes")

    # Check if buffer size is compatible with int16 (2 bytes per sample)
    if len(audio_data) % 2 != 0:
        logger.warning(f"Audio buffer size {len(audio_data)} is not a multiple of 2, truncating to fit int16")
        # Truncate to even size
        audio_data = audio_data[:len(audio_data) - (len(audio_data) % 2)]
        logger.info(f"Truncated audio to {len(audio_data)} bytes")

    global model, current_status, status_details
    if model is None:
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


            current_status = ServiceStatus.READY
            status_details = {
                "model": Config.WHISPER_MODEL,
                "device": Config.WHISPER_DEVICE,
                "compute_type": Config.WHISPER_COMPUTE_TYPE
            }

            logger.info("Whisper model loaded successfully")
            logger.info(f"Service status: {current_status}")

        except Exception as e:
            current_status = ServiceStatus.ERROR
            status_details = {"error": str(e)}
            logger.error(f"Failed to load Whisper model: {e}")
            logger.error(f"Service status: {current_status}")
            raise

    try:
        decoded_pcm = _decode_audio_to_pcm_s16le_16k_mono(audio_data, filename=filename, content_type=content_type)
        logger.info(f"Decoded audio to PCM: {len(decoded_pcm)} bytes")

        logger.info("Converting audio data to numpy array")
        if len(decoded_pcm) % 2 != 0:
            decoded_pcm = decoded_pcm[: len(decoded_pcm) - 1]
        audio_np = np.frombuffer(decoded_pcm, dtype=np.int16).flatten().astype(np.float32) / 32768.0
        logger.info(f"Audio converted to numpy array with shape: {audio_np.shape}")

        # Check if audio is long enough (minimum ~0.1 seconds at 16kHz)
        min_samples = int(16000 * 0.1)  # 0.1 second minimum
        if len(audio_np) < min_samples:
            logger.warning(f"Audio too short: {len(audio_np)} samples, minimum {min_samples} samples")
            # Pad with silence if too short
            padding = np.zeros(min_samples - len(audio_np))
            audio_np = np.concatenate([audio_np, padding])
            logger.info(f"Padded audio to {len(audio_np)} samples")

        # Check audio levels
        rms = np.sqrt(np.mean(audio_np**2))
        logger.info(f"Audio RMS level: {rms:.4f}")
        if rms < 0.001:  # Very quiet audio
            logger.warning(f"Audio RMS level {rms:.4f} is very low, transcription may fail")

        logger.info("Starting Whisper transcription")
        segments, info = model.transcribe(
            audio_np,
            language=None,  # Always auto-detect language
            task="transcribe",
            beam_size=5,  # Better quality for final
            best_of=5
        )
        logger.info(f"Transcription completed - detected language: {info.language}")

        # Extract the full text
        full_text = " ".join([segment.text for segment in segments])
        full_text = full_text.strip()  # Remove leading/trailing whitespace

        logger.info(f"Transcription result: '{full_text[:100]}{'...' if len(full_text) > 100 else ''}'")

        return {
            "text": full_text,
            "language": info.language,
            "language_probability": info.language_probability,
        }

    except Exception as e:
        logger.error(f"Transcription failed: {e}")
        raise


# Periodic cleanup of old jobs
async def cleanup_old_jobs():
    """Periodically remove old jobs to free memory"""
    while True:
        await asyncio.sleep(300)  # Run every 5 minutes
        now = datetime.now()
        to_remove = []
        for job_id, job in jobs_by_id.items():
            if job.finished_at and (now - job.finished_at).total_seconds() > JOB_TTL_SECONDS:
                to_remove.append(job_id)
        for job_id in to_remove:
            del jobs_by_id[job_id]
            logger.debug(f"Cleaned up old job: {job_id}")


# Configure root logger
root_logger = setup_logger("laas", logging.INFO)
logger = setup_logger(__name__)

# Ensure logs are immediately flushed (important for Docker)
root_handlers = logging.getLogger().handlers
if root_handlers:
    root_handlers[0].stream.reconfigure(line_buffering=True)

# Disable FastAPI default logging to avoid conflicts
logging.getLogger("uvicorn").setLevel(logging.WARNING)
logging.getLogger("uvicorn.access").setLevel(logging.WARNING)
logging.getLogger("fastapi").setLevel(logging.WARNING)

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
    description="HTTP Speech-to-Text API"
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
    global model, current_status, status_details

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
        

        
        current_status = ServiceStatus.READY
        status_details = {
            "model": Config.WHISPER_MODEL,
            "device": Config.WHISPER_DEVICE,
            "compute_type": Config.WHISPER_COMPUTE_TYPE
        }
        
        logger.info("Whisper model loaded successfully")
        logger.info("Application startup completed")
        logger.info(f"Service status: {current_status}")

        # Start the audio processing worker
        asyncio.create_task(audio_worker())
        logger.info("Audio processing worker started")
        
        # Start job cleanup task
        asyncio.create_task(cleanup_old_jobs())
        logger.info("Job cleanup task started")
        
    except Exception as e:
        current_status = ServiceStatus.ERROR
        status_details = {"error": str(e)}
        logger.error(f"Failed to load Whisper model: {e}")
        logger.error(f"Service status: {current_status}")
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
        "model_loaded": model is not None,
    }
    logger.info(f"Health check requested - Status: {current_status}, Model loaded: {model is not None}")
    return status


@app.get("/dashboard")
async def dashboard():
    """Serve the status dashboard with QR Code"""
    try:
        ip_address = get_ip_address()
        port = 8000
        host_str = f"{ip_address}:{port}"

        # Read template file
        template_path = os.path.join(os.path.dirname(__file__), "templates", "dashboard.html")
        with open(template_path, "r", encoding="utf-8") as f:
            html_content = f.read()

        # Replace placeholders
        html_content = html_content.replace("{{status}}", current_status)
        html_content = html_content.replace("{{host_str}}", host_str)
        html_content = html_content.replace("{{ws_url}}", f"http://{host_str}")
        html_content = html_content.replace("{{debug_info}}", json.dumps(status_details, indent=2))

        return HTMLResponse(content=html_content)
    except Exception as e:
        return f"<html><body><h1>Error</h1><p>{str(e)}</p></body></html>"


@app.get("/queue")
async def get_queue_state():
    """Get the current state of the audio processing queue."""
    items = []
    for job in jobs_by_id.values():
        items.append({
            "job_id": job.job_id,
            "session_id": job.session_id,
            "audio_id": job.audio_id,
            "status": job.status,
            "created_at": job.created_at.isoformat(),
            "started_at": job.started_at.isoformat() if job.started_at else None,
            "finished_at": job.finished_at.isoformat() if job.finished_at else None,
            "error": job.error,
        })
    return {
        "queue_length": job_queue.qsize(),
        "jobs": items,
    }


@app.post("/stt/jobs")
async def create_stt_job(
    audio: UploadFile = File(...),
    language: str = Form("uk"),
    segment_id: str = Form(...),
    session_id: str = Form(...),
    start_ms: int = Form(0),
):
    """Enqueue a new STT transcription job."""
    try:
        # Read audio data
        audio_data = await audio.read()
        
        # Generate IDs
        job_id = str(uuid.uuid4())
        audio_id = str(uuid.uuid4())
        
        # Create job
        job = AudioJob(
            job_id=job_id,
            session_id=session_id,
            audio_id=audio_id,
            language=language,
            audio_data=audio_data,
            audio_filename=audio.filename,
            audio_content_type=audio.content_type,
            created_at=datetime.now(),
        )
        
        # Add to queue and map
        jobs_by_id[job_id] = job
        await job_queue.put(job)
        
        logger.info(f"Enqueued STT job {job_id} for {len(audio_data)} bytes of audio")
        
        return JSONResponse(status_code=202, content={
            "job_id": job_id,
            "status": "PENDING",
            "message": "Job enqueued successfully",
        })
        
    except Exception as e:
        logger.error(f"Failed to create STT job: {e}")
        raise HTTPException(status_code=500, detail=f"Failed to enqueue job: {str(e)}")


@app.get("/stt/jobs/{job_id}")
async def get_stt_job_status(job_id: str):
    """Get the status and result of a transcription job."""
    job = jobs_by_id.get(job_id)
    if not job:
        raise HTTPException(status_code=404, detail="Job not found")
    
    response = {
        "job_id": job.job_id,
        "status": job.status,
        "created_at": job.created_at.isoformat(),
        "started_at": job.started_at.isoformat() if job.started_at else None,
        "finished_at": job.finished_at.isoformat() if job.finished_at else None,
    }
    
    if job.error:
        response["error"] = job.error
    
    if job.result:
        response["result"] = job.result
    
    return response


@app.get("/stt/jobs/{job_id}/wait")
async def wait_for_stt_job(job_id: str, timeout_s: int = Query(25, le=60)):
    """Wait for a transcription job to complete (long-poll)."""
    job = jobs_by_id.get(job_id)
    if not job:
        raise HTTPException(status_code=404, detail="Job not found")
    
    try:
        await asyncio.wait_for(job.done_event.wait(), timeout=timeout_s)
    except asyncio.TimeoutError:
        # Return current status if not done
        pass
    
    # Return the same as get_stt_job_status
    response = {
        "job_id": job.job_id,
        "status": job.status,
        "created_at": job.created_at.isoformat(),
        "started_at": job.started_at.isoformat() if job.started_at else None,
        "finished_at": job.finished_at.isoformat() if job.finished_at else None,
    }
    
    if job.error:
        response["error"] = job.error
    
    if job.result:
        response["result"] = job.result
    
    return response


@app.post("/test/process/{job_id}")
async def test_process_job(job_id: str):
    """Test endpoint to process a job synchronously."""
    job = jobs_by_id.get(job_id)
    if not job:
        raise HTTPException(status_code=404, detail="Job not found")
    
    try:
        await process_job(job)
        job.status = "DONE"
        job.done_event.set()
        logger.info(f"Test processed job {job_id}")
    except Exception as e:
        job.status = "ERROR"
        job.error = str(e)
        job.done_event.set()
        logger.error(f"Test process failed for job {job_id}: {e}")
    
    return {"status": "processed"}


@app.post("/sessions/start")
async def start_session():
    """Start a new session."""
    session_id = str(uuid.uuid4())
    session = Session(session_id=session_id)
    sessions_by_id[session_id] = session
    logger.info(f"Started session {session_id}")
    return {"session_id": session_id, "status": "ACTIVE"}


@app.post("/sessions/{session_id}/finish")
async def finish_session(session_id: str):
    """Finish a session."""
    if session_id not in sessions_by_id:
        logger.warning(f"Attempted to finish non-existent session {session_id}")
        raise HTTPException(status_code=404, detail="Session not found")
    session = sessions_by_id[session_id]
    session.status = "FINISHED"
    session.finished_at = datetime.now()
    logger.info(f"Finished session {session_id}")
    return {"session_id": session_id, "status": "FINISHED"}


@app.get("/sessions/{session_id}")
async def get_session(session_id: str):
    """Get session status."""
    if session_id not in sessions_by_id:
        logger.warning(f"Attempted to get non-existent session {session_id}")
        raise HTTPException(status_code=404, detail="Session not found")
    session = sessions_by_id[session_id]
    logger.debug(f"Retrieved session {session_id} status: {session.status}")
    return {"session_id": session.session_id, "status": session.status, "created_at": session.created_at.isoformat() if session.created_at else None, "finished_at": session.finished_at.isoformat() if session.finished_at else None}


@app.post("/sessions/{session_id}/ping")
async def ping_session(session_id: str):
    """Ping a session."""
    if session_id not in sessions_by_id:
        logger.warning(f"Ping for non-existent session {session_id}")
        raise HTTPException(status_code=404, detail="Session not found")
    logger.debug(f"Ping received for session {session_id}")
    return {"pong": True, "session_id": session_id}


@app.post("/settings")
async def set_settings(request: Request):
    """Set global settings."""
    data = await request.json()
    settings.update(data)
    logger.info(f"Settings updated: {settings}")
    return {"status": "updated", "settings": settings}


@app.on_event("shutdown")
async def shutdown():
    """Cleanup on shutdown"""
    logger.info("Application shutdown complete")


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
