import os
import pprint
from typing import Any, Optional

import pytest
from fastapi.testclient import TestClient

from app.main import app


@pytest.fixture(scope="session")
def client():
    with TestClient(app) as c:
        yield c


@pytest.fixture()
def log():
    def _dump_response(response: Any) -> dict:
        req = getattr(response, "request", None)
        request_info = None
        if req is not None:
            request_info = {
                "method": getattr(req, "method", None),
                "url": str(getattr(req, "url", "")),
            }

        try:
            body: Any = response.json()
        except Exception:
            body = getattr(response, "text", None)

        return {
            "status_code": getattr(response, "status_code", None),
            "request": request_info,
            "body": body,
        }

    def _log(title: str, response: Optional[Any] = None, extra: Optional[Any] = None):
        print("\n" + "=" * 90)
        print(title)
        if extra is not None:
            print("extra:")
            print(pprint.pformat(extra, width=120))
        if response is not None:
            print("response:")
            print(pprint.pformat(_dump_response(response), width=120))
        print("=" * 90)

    return _log


@pytest.fixture(scope="session")
def audio_bytes() -> bytes:
    audio_path = os.path.abspath(
        os.path.join(os.path.dirname(__file__), "..", "media", "test_1sec.wav")
    )
    with open(audio_path, "rb") as f:
        return f.read()
