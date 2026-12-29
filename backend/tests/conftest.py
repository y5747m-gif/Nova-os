import os
import sys
from pathlib import Path

import pytest

# Make the `app` package importable when running pytest from backend/.
BACKEND = Path(__file__).resolve().parent.parent
if str(BACKEND) not in sys.path:
    sys.path.insert(0, str(BACKEND))

from fastapi.testclient import TestClient  # noqa: E402
from app.main import app  # noqa: E402


@pytest.fixture(autouse=True)
def _fake_ffprobe(monkeypatch):
    """The sandbox/CI may not have ffmpeg. Duration probing is patched to a
    fixed 60s so HTTP-layer tests don't depend on ffprobe being installed.
    (In production the Docker image ships ffmpeg, and the real probe runs.)"""
    from app import validation

    monkeypatch.setattr(validation, "probe_duration_seconds", lambda path: 60.0)


@pytest.fixture(autouse=True)
def _isolated_ratelimit(monkeypatch, tmp_path):
    """Each test gets a fresh rate-limit counter file (quota isolation)."""
    from app.ratelimit import ratelimiter

    monkeypatch.setattr(ratelimiter, "file_path", tmp_path / "ratelimit.json")


@pytest.fixture()
def client():
    return TestClient(app)
