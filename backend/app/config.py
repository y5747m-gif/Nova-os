"""Configuration for the Safa separation backend.

All limits are loaded from environment variables so the same image can run
in development, on a VPS, or on a serverless container without code changes.
"""
from __future__ import annotations

import os
from pathlib import Path

BASE_DIR = Path(__file__).resolve().parent.parent
JOBS_DIR = Path(os.environ.get("SAFA_JOBS_DIR", BASE_DIR / "jobs"))
TEMP_DIR = Path(os.environ.get("SAFA_TEMP_DIR", BASE_DIR / "tmp"))


def _bool(value: str | None, default: bool = False) -> bool:
    if value is None:
        return default
    return value.strip().lower() in {"1", "true", "yes", "on"}


class Settings:
    # --- Network / CORS -------------------------------------------------
    # Origins allowed to call the API (comma separated). Default allows the
    # web build and the local dev server; override in production.
    allowed_origins: list[str] = [
        o.strip()
        for o in os.environ.get(
            "SAFA_ALLOWED_ORIGINS",
            "http://localhost:5173,http://127.0.0.1:5173,https://safa.app",
        ).split(",")
        if o.strip()
    ]

    # --- Storage --------------------------------------------------------
    jobs_dir: Path = JOBS_DIR
    temp_dir: Path = TEMP_DIR
    # Files are deleted automatically after this many seconds (default 1h).
    job_ttl_seconds: int = int(os.environ.get("SAFA_JOB_TTL", "3600"))
    # Safety cap so a mis-behaving client cannot fill the disk.
    max_total_jobs: int = int(os.environ.get("SAFA_MAX_JOBS", "500"))

    # --- Upload limits --------------------------------------------------
    max_upload_bytes: int = int(os.environ.get("SAFA_MAX_UPLOAD_MB", "50")) * 1024 * 1024
    max_duration_seconds: int = int(os.environ.get("SAFA_MAX_DURATION_SEC", "600"))  # 10 min
    # Pro tier allows longer clips.
    max_duration_seconds_pro: int = int(os.environ.get("SAFA_MAX_DURATION_PRO_SEC", "600"))

    # --- Engine ---------------------------------------------------------
    # "demucs" (htdemucs) is the primary engine. "spleeter" is the lighter
    # fallback used automatically when Demucs fails or is unavailable.
    primary_engine: str = os.environ.get("SAFA_ENGINE", "demucs")  # demucs | spleeter
    demucs_model: str = os.environ.get("SAFA_DEMUCS_MODEL", "htdemucs")
    # Number of parallel workers that actually run separation.
    workers: int = int(os.environ.get("SAFA_WORKERS", "2"))
    # Use a GPU when available (Demucs auto-detects CUDA).
    prefer_gpu: bool = _bool(os.environ.get("SAFA_PREFER_GPU"), True)

    # --- Rate limiting (free tier, anonymous, by IP) --------------------
    free_daily_limit: int = int(os.environ.get("SAFA_FREE_DAILY", "3"))
    free_max_duration_seconds: int = int(os.environ.get("SAFA_FREE_MAX_DURATION", "300"))  # 5 min
    # Optional Redis URL. When empty the server uses an in-process queue and
    # a file-backed counter for rate limits (fine for a single instance / v1).
    redis_url: str | None = os.environ.get("SAFA_REDIS_URL") or None

    # --- Output ---------------------------------------------------------
    mp3_bitrate: str = os.environ.get("SAFA_MP3_BITRATE", "320k")
    sample_rate: int = int(os.environ.get("SAFA_SAMPLE_RATE", "44100"))

    def ensure_dirs(self) -> None:
        self.jobs_dir.mkdir(parents=True, exist_ok=True)
        self.temp_dir.mkdir(parents=True, exist_ok=True)


settings = Settings()
settings.ensure_dirs()
