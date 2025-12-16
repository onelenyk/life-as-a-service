def test_send_audio(client, audio_bytes, log):
    response = client.post("/sessions/start")
    log("POST /sessions/start", response)
    assert response.status_code == 200
    session_id = response.json()["session_id"]
    log("session_id", extra=session_id)

    response = client.post(
        "/stt/jobs",
        files={"audio": ("audio.wav", audio_bytes, "audio/wav")},
        data={"language": "uk", "segment_id": "test", "session_id": session_id},
    )
    log("POST /stt/jobs", response, extra={"audio_bytes": len(audio_bytes)})
    assert response.status_code == 202
    job_id = response.json()["job_id"]
    log("job_id", extra=job_id)

    response = client.post(f"/test/process/{job_id}")
    log(f"POST /test/process/{job_id}", response)
    assert response.status_code == 200

    response = client.get(f"/stt/jobs/{job_id}")
    log(f"GET /stt/jobs/{job_id}", response)
    assert response.status_code == 200

    data = response.json()
    assert data["status"] == "DONE"
    assert "result" in data
    assert "text" in data["result"]
