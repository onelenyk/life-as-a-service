import os
import pytest
from fastapi.testclient import TestClient
from app.main import app


pytest.skip("Replaced by split tests: test_connection.py, test_session.py, test_audio.py", allow_module_level=True)


@pytest.fixture(scope="session")
def client():
    """Create test client for FastAPI app"""
    with TestClient(app) as c:
        yield c


def read_test_audio_bytes() -> bytes:
    audio_path = os.path.abspath(
        os.path.join(os.path.dirname(__file__), "..", "media", "wokbalance.wav")
    )
    with open(audio_path, "rb") as f:
        return f.read()


def test_session_create_and_end(client):
    """Test1: Create and end session"""
    response = client.post("/sessions/start")
    assert response.status_code == 200
    
    data = response.json()
    assert "session_id" in data
    session_id = data["session_id"]
    
    # End session
    response = client.post(f"/sessions/{session_id}/finish")
    assert response.status_code == 200
    
    data = response.json()
    assert data["status"] == "FINISHED"


def test_send_audio_check_status_request_data(client):
    """Test2: Send audio, check status, request data"""
    # Start session
    response = client.post("/sessions/start")
    assert response.status_code == 200
    session_id = response.json()["session_id"]
    
    # Send audio
    audio_data = read_test_audio_bytes()
    response = client.post("/stt/jobs", 
                          files={"audio": ("audio.wav", audio_data, "audio/wav")}, 
                          data={"language": "uk", "segment_id": "test", "session_id": session_id})
    assert response.status_code == 202
    job_id = response.json()["job_id"]
    
    # Process the job synchronously for testing
    response = client.post(f"/test/process/{job_id}")
    assert response.status_code == 200
    
    # Check status
    response = client.get(f"/stt/jobs/{job_id}")
    assert response.status_code == 200
    data = response.json()
    assert data["status"] == "DONE"
    assert "result" in data


def test_send_few_audios(client):
    """Test3: Send few audios with flow above"""
    # Start session
    response = client.post("/sessions/start")
    assert response.status_code == 200
    session_id = response.json()["session_id"]
    
    jobs = []
    for i in range(3):
        audio_data = read_test_audio_bytes()
        response = client.post("/stt/jobs", 
                              files={"audio": ("audio.wav", audio_data, "audio/wav")}, 
                              data={"language": "uk", "segment_id": f"test{i}", "session_id": session_id})
        assert response.status_code == 202
        jobs.append(response.json()["job_id"])
    
    # Process each job synchronously for testing
    for job_id in jobs:
        response = client.post(f"/test/process/{job_id}")
        assert response.status_code == 200
    
    # Check each job
    for job_id in jobs:
        response = client.get(f"/stt/jobs/{job_id}")
        assert response.status_code == 200
        data = response.json()
        assert data["status"] == "DONE"
        assert "result" in data


def test_health_endpoint(client):
    """Test the health check endpoint"""
    response = client.get("/health")
    assert response.status_code == 200
    
    data = response.json()
    assert "status" in data
    assert "details" in data
    assert "model_loaded" in data
