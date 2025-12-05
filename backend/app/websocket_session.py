import asyncio
import uuid
from typing import Dict, Optional, Any, List
from datetime import datetime, timedelta
import json
import base64
import io
import wave
import logging

logger = logging.getLogger(__name__)


class WebSocketSession:
    """Manages a single WebSocket connection session"""
    
    def __init__(self, websocket, session_id: str = None):
        self.websocket = websocket
        self.session_id = session_id or str(uuid.uuid4())
        self.created_at = datetime.now()
        self.last_activity = datetime.now()
        self.is_active = True
        self.config = {}
        self.audio_buffer = io.BytesIO()
        self.transcription_task = None
        
    async def send_message(self, message_type: str, data: Dict[str, Any]):
        """Send a message to the client"""
        message = {
            "type": message_type,
            "session_id": self.session_id,
            **data
        }
        try:
            await self.websocket.send_json(message)
            self.update_activity()
        except Exception as e:
            logger.error(f"Failed to send message to session {self.session_id}: {e}")
            self.is_active = False
    
    async def send_error(self, error_message: str):
        """Send an error message"""
        await self.send_message("error", {"error": error_message})
    
    def update_activity(self):
        """Update last activity timestamp"""
        self.last_activity = datetime.now()
    
    def add_audio_chunk(self, audio_data: bytes):
        """Add audio chunk to buffer"""
        self.audio_buffer.write(audio_data)
        self.update_activity()
    
    def get_audio_data(self) -> bytes:
        """Get accumulated audio data"""
        self.audio_buffer.seek(0)
        return self.audio_buffer.read()
    
    def clear_audio_buffer(self):
        """Clear audio buffer"""
        self.audio_buffer = io.BytesIO()
    
    def is_expired(self, timeout_minutes: int = 30) -> bool:
        """Check if session has expired due to inactivity"""
        return datetime.now() - self.last_activity > timedelta(minutes=timeout_minutes)
    
    async def close(self):
        """Close the session"""
        self.is_active = False
        if self.transcription_task:
            self.transcription_task.cancel()
        try:
            await self.websocket.close()
        except:
            pass


class SessionManager:
    """Manages multiple WebSocket sessions"""
    
    def __init__(self):
        self.sessions: Dict[str, WebSocketSession] = {}
        self.cleanup_task = None
    
    def create_session(self, websocket) -> WebSocketSession:
        """Create a new session"""
        session = WebSocketSession(websocket)
        self.sessions[session.session_id] = session
        logger.info(f"Created session {session.session_id}")
        return session
    
    def get_session(self, session_id: str) -> Optional[WebSocketSession]:
        """Get session by ID"""
        return self.sessions.get(session_id)
    
    def remove_session(self, session_id: str):
        """Remove a session"""
        if session_id in self.sessions:
            session = self.sessions.pop(session_id)
            asyncio.create_task(session.close())
            logger.info(f"Removed session {session_id}")
    
    async def cleanup_expired_sessions(self):
        """Clean up expired sessions"""
        expired_ids = [
            session_id for session_id, session in self.sessions.items()
            if session.is_expired()
        ]
        for session_id in expired_ids:
            self.remove_session(session_id)
    
    async def start_cleanup_task(self):
        """Start periodic cleanup task"""
        if not self.cleanup_task:
            self.cleanup_task = asyncio.create_task(self._cleanup_loop())
    
    async def stop_cleanup_task(self):
        """Stop cleanup task"""
        if self.cleanup_task:
            self.cleanup_task.cancel()
            self.cleanup_task = None
    
    async def _cleanup_loop(self):
        """Periodic cleanup loop"""
        while True:
            try:
                await asyncio.sleep(300)  # Check every 5 minutes
                await self.cleanup_expired_sessions()
            except asyncio.CancelledError:
                break
            except Exception as e:
                logger.error(f"Cleanup task error: {e}")
    
    async def shutdown_all(self):
        """Shutdown all sessions"""
        for session_id in list(self.sessions.keys()):
            self.remove_session(session_id)
        await self.stop_cleanup_task()


# Global session manager
session_manager = SessionManager()
