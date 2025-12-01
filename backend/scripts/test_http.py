#!/usr/bin/env python3
"""
Test the HTTP POST /stt endpoint with an MP3 file (converted to WAV first).
"""

import asyncio
import json
import os
import subprocess
import requests

INPUT_MP3 = "Vocaroo 01 Dec 2025 22_09_55 GMT+0200 17eEUeuJ97Va.mp3"
LOCAL_WAV = "converted.wav"

def convert_mp3_to_wav():
    """Convert MP3 to 16‑kHz mono WAV using ffmpeg."""
    if os.path.exists(LOCAL_WAV):
        print(f"Using existing {LOCAL_WAV}")
        return

    if not os.path.exists(INPUT_MP3):
        raise FileNotFoundError(f"Input file {INPUT_MP3} not found. Place it in the backend directory.")

    print(f"Converting {INPUT_MP3} to {LOCAL_WAV} (16kHz mono)...")
    cmd = [
        "ffmpeg",
        "-i", INPUT_MP3,
        "-ar", "16000",      # sample rate 16kHz
        "-ac", "1",          # mono
        "-acodec", "pcm_s16le",
        "-y",                # overwrite output
        LOCAL_WAV,
    ]
    try:
        subprocess.run(cmd, check=True, capture_output=True)
        print("Conversion complete.")
    except subprocess.CalledProcessError as e:
        print("ffmpeg conversion failed:", e.stderr.decode())
        raise

def test_http_stt():
    convert_mp3_to_wav()
    url = "http://localhost:8000/stt"
    print(f"POST {url}")

    with open(LOCAL_WAV, "rb") as f:
        files = {"audio": (LOCAL_WAV, f, "audio/wav")}
        data = {
            # omit language for auto-detect
            "segment_id": "test-chunk-001",
            "start_ms": 0,
        }
        print("Sending request...")
        try:
            response = requests.post(url, files=files, data=data, timeout=180)
            print("\n--- Response ---")
            print("Status:", response.status_code)
            print("Headers:", dict(response.headers))
            try:
                resp_json = response.json()
                print("Body:")
                print(json.dumps(resp_json, indent=2, ensure_ascii=False))
            except json.JSONDecodeError:
                print("Raw body:", response.text)
        except requests.exceptions.RequestException as e:
            print("Request failed:", e)

if __name__ == "__main__":
    test_http_stt()
