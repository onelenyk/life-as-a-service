import logging
import sys
from datetime import datetime
from typing import Optional, Dict, Any

class ColoredFormatter(logging.Formatter):
    """Custom formatter with colors for different log levels"""
    grey = "\x1b[38;20m"
    yellow = "\x1b[33;20m"
    red = "\x1b[31;20m"
    bold_red = "\x1b[31;1m"
    reset = "\x1b[0m"
    blue = "\x1b[34;20m"
    
    FORMAT = "[%(asctime)s] %(levelname)-8s [%(name)s] %(message)s"
    
    FORMATS = {
        logging.DEBUG: grey + FORMAT + reset,
        logging.INFO: blue + FORMAT + reset,
        logging.WARNING: yellow + FORMAT + reset,
        logging.ERROR: red + FORMAT + reset,
        logging.CRITICAL: bold_red + FORMAT + reset
    }
    
    def format(self, record):
        log_fmt = self.FORMATS.get(record.levelno)
        formatter = logging.Formatter(log_fmt, datefmt='%Y-%m-%d %H:%M:%S')
        return formatter.format(record)

class RequestLogger:
    """Utility class for logging HTTP/WebSocket requests and responses"""
    
    @staticmethod
    def log_request(
        logger: logging.Logger,
        request_id: str,
        method: str,
        path: str,
        headers: Optional[Dict[str, str]] = None,
        body: Any = None
    ):
        logger.info(
            f"[REQ {request_id}] {method} {path}\n"
            f"Headers: {headers}\n"
            f"Body: {body if body else 'None'}"
        )
    
    @staticmethod
    def log_response(
        logger: logging.Logger,
        request_id: str,
        status_code: int,
        headers: Optional[Dict[str, str]] = None,
        body: Any = None
    ):
        logger.info(
            f"[RES {request_id}] Status: {status_code}\n"
            f"Headers: {headers}\n"
            f"Body: {body if body else 'None'}"
        )
    
    @staticmethod
    def log_websocket(
        logger: logging.Logger,
        session_id: str,
        message_type: str,
        direction: str,
        data: Any = None,
        size_bytes: Optional[int] = None
    ):
        size_info = f" ({size_bytes} bytes)" if size_bytes is not None else ""
        logger.debug(
            f"[WS {session_id}] {direction.upper()} {message_type}{size_info}: {data}"
        )

def setup_logger(name: str, level: int = logging.INFO) -> logging.Logger:
    """Set up a logger with the given name and level"""
    logger = logging.getLogger(name)
    logger.setLevel(level)
    
    # Create console handler with colored formatter
    console_handler = logging.StreamHandler(sys.stdout)
    console_handler.setFormatter(ColoredFormatter())
    
    # Add handler if not already added
    if not logger.handlers:
        logger.addHandler(console_handler)
    
    return logger

# Create a default logger
logger = setup_logger(__name__)
