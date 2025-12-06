import socket
import os

def get_ip_address():
    """
    Attempt to guess the primary IP address.
    If running in Docker, this might return the container IP (172.x), 
    which is useless for external clients unless using host networking.
    
    We allow overriding via ADVERTISE_IP env var.
    """
    env_ip = os.getenv("ADVERTISE_IP")
    if env_ip:
        return env_ip

    try:
        # Connect to a public DNS to find our outbound IP
        s = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
        s.connect(("8.8.8.8", 80))
        ip = s.getsockname()[0]
        s.close()
        return ip
    except Exception:
        return "127.0.0.1"
