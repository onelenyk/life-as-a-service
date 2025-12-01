#!/usr/bin/env python3
"""
Simple test client for the /ws/stt WebSocket endpoint.
It downloads a short public-domain WAV file and streams it to the backend.
"""

import asyncio
import json
import os
import subprocess
import websockets

# Paths
INPUT_WAV = "wokbalance.wav"  # Your existing WAV file

def ensure_wav_ready():
    """Check that the WAV file exists."""
    if not os.path.exists(INPUT_WAV):
        raise FileNotFoundError(f"WAV file {INPUT_WAV} not found. Place it in the backend directory.")
    print(f"Using existing WAV: {INPUT_WAV}")


async def test_stt_websocket():
    ensure_wav_ready()
    uri = "ws://localhost:8000/ws/stt"
    print(f"Connecting to {uri}")

    try:
        async with websockets.connect(uri) as ws:
            # 1. Send metadata
            metadata = {
                "language": "uk",  # try Ukrainian; fallback to auto if not detected
                "segment_id": "test-chunk-001",
                "start_ms": 0,
            }
            await ws.send(json.dumps(metadata))
            print("Sent metadata:", metadata)

            # 2. Send the audio file as binary
            with open(INPUT_WAV, "rb") as f:
                audio_bytes = f.read()
            await ws.send(audio_bytes)
            print(f"Sent {len(audio_bytes)} bytes of audio")

            # 3. Send end-of-audio marker (empty bytes) to trigger transcription
            await ws.send(b"")
            print("Sent end-of-audio marker")

            # 4. Receive the JSON response (with timeout) before closing
            try:
                print("Waiting for transcription (may take up to 60 seconds)...")
                response = await asyncio.wait_for(ws.recv(), timeout=60)
                print("\n--- Server response ---")
                try:
                    resp_json = json.loads(response)
                    print(json.dumps(resp_json, indent=2, ensure_ascii=False))
                except json.JSONDecodeError:
                    print("Raw response:", response)
            except asyncio.TimeoutError:
                print("Timed out waiting for server response")

            # 5. Close now
            await ws.close()
            print("Closed WebSocket")

    except Exception as e:
        print("Error during WebSocket test:", e)


if __name__ == "__main__":
    asyncio.run(test_stt_websocket())
