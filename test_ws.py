#!/usr/bin/env python3
"""
Test the corrected WebSocket protocol
"""

import asyncio
import json
import websockets

async def test_websocket_protocol():
    uri = "ws://localhost:8000/ws/stt"
    print(f"Testing WebSocket protocol: {uri}")

    try:
        async with websockets.connect(uri) as websocket:
            # Send StartSession message as direct JSON (no type wrapper)
            start_session = {
                "language": "uk",
                "session_id": "test-session-123"
            }

            print(f"Sending StartSession: {json.dumps(start_session)}")
            await websocket.send(json.dumps(start_session))

            # Wait for response
            try:
                response = await asyncio.wait_for(websocket.recv(), timeout=5.0)
                print(f"Received: {response}")

                # Parse response
                resp_data = json.loads(response)
                print(f"Parsed response: {json.dumps(resp_data, indent=2)}")

            except asyncio.TimeoutError:
                print("Timeout waiting for response")

            # Close connection
            await websocket.close()
            print("Connection closed")

    except Exception as e:
        print(f"Error: {e}")

if __name__ == "__main__":
    asyncio.run(test_websocket_protocol())
