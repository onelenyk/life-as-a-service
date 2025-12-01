import os
from fastapi import FastAPI, WebSocket, WebSocketDisconnect
from fastapi.middleware.cors import CORSMiddleware
from fastapi.responses import JSONResponse
from faster_whisper import WhisperModel

MODEL_SIZE = os.getenv("WHISPER_MODEL", "base")  # use base for faster testing.strip()
MODEL_DEVICE = os.getenv("WHISPER_DEVICE", "cpu").strip()
MODEL_COMPUTE_TYPE = os.getenv("WHISPER_COMPUTE_TYPE", "int8").strip()

app = FastAPI(title="LAAS STT Backend", version="0.1.0")

app.add_middleware(
    CORSMiddleware,
    allow_origins=["*"],
    allow_credentials=True,
    allow_methods=["*"],
    allow_headers=["*"],
)


@app.on_event("startup")
async def load_model():
    global model
    model = WhisperModel(
        MODEL_SIZE,
        device=MODEL_DEVICE,
        compute_type=MODEL_COMPUTE_TYPE,
    )


@app.get("/health")
async def health():
    return {"status": "ok", "model": MODEL_SIZE, "websocket_only": True}


@app.websocket("/ws/stt")
async def websocket_stt(websocket: WebSocket):
    """WebSocket endpoint for real-time speech-to-text"""
    print("[WS] New connection incoming")
    await websocket.accept()
    print("[WS] Connection accepted")
    import tempfile
    import json
    try:
        # Optional initial metadata message from client (JSON text)
        print("[WS] Waiting for first message...")
        first_message = await websocket.receive()
        print("[WS] Received first message type:", list(first_message.keys()))
        metadata = {}
        if "text" in first_message and first_message["text"]:
            try:
                metadata = json.loads(first_message["text"])
                print("[WS] Parsed metadata:", metadata)
            except Exception as e:
                print("[WS] Failed to parse metadata:", e)
                metadata = {}
        language = metadata.get("language", None)  # None for auto-detect
        segment_id = metadata.get("segment_id", "")
        start_ms = int(metadata.get("start_ms", 0))

        print(f"[WS] Received metadata: language={language}, segment_id={segment_id}, start_ms={start_ms}")

        # Receive binary frames until client closes or sends a close frame
        bytes_received = 0
        audio_data = b""
        
        while True:
            try:
                message = await websocket.receive()
                print("[WS] Received message type:", list(message.keys()))
                if "type" in message and message["type"] == "websocket.disconnect":
                    print("[WS] Got disconnect signal")
                    break
                data = message.get("bytes")
                if data is None:
                    continue
                if len(data) == 0:
                    print("[WS] Received end-of-audio marker")
                    break
                audio_data += data
                bytes_received += len(data)
            except WebSocketDisconnect:
                print("[WS] Client disconnected")
                break
        print(f"[WS] Finished receiving audio: {bytes_received} bytes")

        # Process transcription
        if bytes_received > 0:
            # Save to temp file for Whisper
            with tempfile.NamedTemporaryFile(suffix=".wav", delete=False) as tmp:
                tmp_path = tmp.name
                tmp.write(audio_data)
            
            try:
                print("[WS] Starting transcription...")
                segments, info = model.transcribe(
                    tmp_path,
                    language=language,
                    task="transcribe",
                    beam_size=5,
                    best_of=5,
                )
                print("[WS] Transcription completed")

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
                    "bytes_received": bytes_received,
                    "mock": False
                }
            finally:
                # Clean up temp file
                os.remove(tmp_path)
                print("[WS] Cleaned up temp file")
        else:
            # No audio data received
            result = {
                "segment_id": segment_id,
                "start_ms": start_ms,
                "language": language or "en",
                "language_probability": 0.0,
                "text": "",
                "segments": [],
                "bytes_received": 0,
                "error": "No audio data received"
            }
        
        print("[WS] Sending result:", result)
        await websocket.send_json(result)
        await websocket.close()
        print("[WS] WebSocket closed after sending result")
        
    except WebSocketDisconnect:
        print("[WS] Client disconnected early")
        return
    except Exception as e:
        print("[WS] Error:", e)
        import traceback
        traceback.print_exc()
        error_result = {
            "segment_id": segment_id if 'segment_id' in locals() else "",
            "start_ms": start_ms if 'start_ms' in locals() else 0,
            "error": str(e),
            "mock": False
        }
        await websocket.send_json(error_result)
        await websocket.close()
