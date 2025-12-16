def test_session_establishing(client, log):
    response = client.post("/sessions/start")
    log("POST /sessions/start", response)
    assert response.status_code == 200

    data = response.json()
    assert "session_id" in data
    session_id = data["session_id"]

    response = client.get(f"/sessions/{session_id}")
    log(f"GET /sessions/{session_id}", response)
    assert response.status_code == 200
    assert response.json()["status"] == "ACTIVE"

    response = client.post(f"/sessions/{session_id}/ping")
    log(f"POST /sessions/{session_id}/ping", response)
    assert response.status_code == 200
    assert response.json()["pong"] is True

    response = client.post(f"/sessions/{session_id}/finish")
    log(f"POST /sessions/{session_id}/finish", response)
    assert response.status_code == 200
    assert response.json()["status"] == "FINISHED"

    response = client.get(f"/sessions/{session_id}")
    log(f"GET /sessions/{session_id} (after finish)", response)
    assert response.status_code == 200
    assert response.json()["status"] == "FINISHED"
