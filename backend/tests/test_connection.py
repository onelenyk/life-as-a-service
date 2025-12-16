def test_connection_health(client, log):
    response = client.get("/health")
    log("GET /health", response)
    assert response.status_code == 200

    data = response.json()
    assert "status" in data
    assert "details" in data
    assert "model_loaded" in data
