"""Smoke tests for the Safa API.

These test the HTTP layer only (validation + status). Real separation is
monkey-patched so the tests don't need Demucs or a GPU.
"""
from fastapi.testclient import TestClient


def _make_mp3_fixture() -> bytes:
    """Minimal valid MP3 header (ID3) — used by the magic-byte checker."""
    return b"ID3\x03\x00\x00\x00\x00\x00\x21" + b"\x00" * 100


def test_health(client):
    r = client.get("/api/health")
    assert r.status_code == 200
    assert r.json()["status"] == "ok"


def test_separate_non_audio_rejected(client):
    r = client.post(
        "/api/separate",
        files={"file": ("evil.mp3", b"definitely not audio", "audio/mpeg")},
    )
    assert r.status_code == 400
    # Honest Egyptian-Arabic error, no crash.
    assert "صوت" in r.json()["error"]


def test_separate_valid_mp3_enqueues(client, monkeypatch):
    from app import separation

    monkeypatch.setattr(
        separation,
        "run_separation",
        lambda job_id, input_path, stems=2, wav=False, pro=False, on_progress=None: {
            "engine": "demucs",
            "vocals": f"/tmp/{job_id}/vocals.mp3",
            "music": f"/tmp/{job_id}/music.mp3",
            "stems": {},
            "wav": {},
        },
    )
    r = client.post(
        "/api/separate",
        files={"file": ("song.mp3", _make_mp3_fixture(), "audio/mpeg")},
    )
    assert r.status_code == 200
    job_id = r.json()["job_id"]

    # Poll until the (mocked) job finishes.
    import time
    for _ in range(50):
        s = client.get(f"/api/status/{job_id}").json()
        if s["status"] in ("done", "error"):
            break
        time.sleep(0.05)
    assert s["status"] == "done"
    assert s["result"]["vocals"].endswith(f"/api/download/{job_id}/vocals")


def test_status_unknown_job(client):
    r = client.get("/api/status/does-not-exist")
    assert r.status_code == 404
