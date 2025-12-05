from typing import Dict, Any, Optional
from abc import ABC, abstractmethod
import json
import logging
import base64
from faster_whisper import WhisperModel
import asyncio
import io
import wave
import numpy as np

logger = logging.getLogger(__name__)


class MessageHandler(ABC):
    """Base class for message handlers"""
    
    @abstractmethod
    async def handle(self, session, message: Dict[str, Any]) -> Optional[Dict[str, Any]]:
        """Handle a message and optionally return a response"""
        pass


class StartSessionHandler(MessageHandler):
    """Handle start_session messages"""
    
    async def handle(self, session, message: Dict[str, Any]) -> Optional[Dict[str, Any]]:
        config = message.get("config", {})
        session.config = {
            "language": config.get("language", "uk"),
            "model": config.get("model", "base"),
            "sample_rate": config.get("sample_rate", 16000),
            "channels": config.get("channels", 1)
        }
        
        logger.info(f"Session {session.session_id} started with config: {session.config}")
        
        return {
            "type": "session_started",
            "session_id": session.session_id
        }


class AudioDataHandler(MessageHandler):
    """Handle audio_data messages"""
    
    def __init__(self, whisper_model: WhisperModel):
        self.whisper_model = whisper_model
    
    async def handle(self, session, message: Dict[str, Any]) -> Optional[Dict[str, Any]]:
        try:
            # Decode base64 audio data
            audio_data = base64.b64decode(message["audio"])
            sequence = message.get("sequence", 0)
            is_final = message.get("isFinal", False)
            
            # Add to buffer
            session.add_audio_chunk(audio_data)
            
            # If this is the final chunk, start transcription
            if is_final:
                if session.transcription_task and not session.transcription_task.done():
                    session.transcription_task.cancel()
                
                session.transcription_task = asyncio.create_task(
                    self._transcribe_audio(session)
                )
            
            return None
            
        except Exception as e:
            logger.error(f"Error handling audio chunk: {e}")
            return {
                "type": "error",
                "error": f"Audio processing error: {str(e)}"
            }
    
    async def _transcribe_audio(self, session):
        """Transcribe accumulated audio"""
        try:
            audio_data = session.get_audio_data()
            if len(audio_data) == 0:
                await session.send_error("No audio data received")
                return
            
            # Convert to WAV format in memory
            wav_data = self._convert_to_wav(audio_data, session.config)
            
            # Save to temporary file for Whisper
            import tempfile
            with tempfile.NamedTemporaryFile(suffix=".wav", delete=False) as tmp:
                tmp.write(wav_data)
                tmp_path = tmp.name
            
            try:
                logger.info(f"Starting transcription for session {session.session_id}")
                
                # Transcribe with Whisper
                segments, info = self.whisper_model.transcribe(
                    tmp_path,
                    language=session.config.get("language"),
                    task="transcribe",
                    beam_size=5,
                    best_of=5,
                )
                
                # Send partial results as they come
                full_text = ""
                seg_list = []
                
                for i, seg in enumerate(segments):
                    segment_text = seg.text.strip()
                    if segment_text:
                        full_text += " " + segment_text
                        seg_list.append({
                            "id": seg.id,
                            "start": seg.start,
                            "end": seg.end,
                            "text": segment_text,
                        })
                        
                        # Send partial result
                        await session.send_message("partial_result", {
                            "text": segment_text,
                            "confidence": 0.8  # Placeholder confidence
                        })
                
                # Send final result
                await session.send_message("final_result", {
                    "text": full_text.strip(),
                    "segments": seg_list,
                    "language": info.language,
                    "language_probability": info.language_probability
                })
                
                logger.info(f"Transcription completed for session {session.session_id}")
                
            finally:
                import os
                os.remove(tmp_path)
                
        except Exception as e:
            logger.error(f"Transcription error for session {session.session_id}: {e}")
            await session.send_error(f"Transcription error: {str(e)}")
        finally:
            session.clear_audio_buffer()
    
    def _convert_to_wav(self, audio_data: bytes, config: Dict[str, Any]) -> bytes:
        """Convert raw audio data to WAV format"""
        # Assuming 16-bit PCM, little endian
        sample_rate = config.get("sample_rate", 16000)
        channels = config.get("channels", 1)
        
        # Create WAV file in memory
        wav_buffer = io.BytesIO()
        
        with wave.open(wav_buffer, 'wb') as wav_file:
            wav_file.setnchannels(channels)
            wav_file.setsampwidth(2)  # 16-bit
            wav_file.setframerate(sample_rate)
            wav_file.writeframes(audio_data)
        
        return wav_buffer.getvalue()


class EndSessionHandler(MessageHandler):
    """Handle end_session messages"""
    
    async def handle(self, session, message: Dict[str, Any]) -> Optional[Dict[str, Any]]:
        logger.info(f"Session {session.session_id} ended")
        
        # Cancel any ongoing transcription
        if session.transcription_task and not session.transcription_task.done():
            session.transcription_task.cancel()
        
        # Clear audio buffer
        session.clear_audio_buffer()
        
        # Return session_finished message
        return {
            "type": "session_finished",
            "session_id": session.session_id
        }


class MessageRouter:
    """Routes messages to appropriate handlers"""
    
    def __init__(self, whisper_model: WhisperModel):
        self.handlers = {
            "start_session": StartSessionHandler(),
            "audio_data": AudioDataHandler(whisper_model),
            "end_session": EndSessionHandler(),
        }
    
    async def route_message(self, session, message: Dict[str, Any]) -> Optional[Dict[str, Any]]:
        """Route message to appropriate handler"""
        message_type = message.get("type")
        
        if not message_type:
            logger.warning(f"Message without type received: {message}")
            return {"type": "error", "error": "Message type required"}
        
        handler = self.handlers.get(message_type)
        if not handler:
            logger.warning(f"Unknown message type: {message_type}")
            return {"type": "error", "error": f"Unknown message type: {message_type}"}
        
        try:
            return await handler.handle(session, message)
        except Exception as e:
            logger.error(f"Error handling message {message_type}: {e}")
            return {"type": "error", "error": f"Handler error: {str(e)}"}
