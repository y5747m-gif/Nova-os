"""Input validation: size, real content-type (magic bytes) and duration.

We never trust the file extension. The type is detected from the first bytes
and the duration is read from the container with ffprobe.
"""
from __future__ import annotations

import subprocess
import tempfile
from pathlib import Path

from .config import settings

# Magic-byte signatures -> canonical MIME type.
# We accept the common lossy/lossless audio containers the prompt lists:
# mp3, m4a (aac/mp4), wav, ogg, flac, opus, aac.
AUDIO_SIGNATURES: dict[bytes, str] = {
    b"ID3": "audio/mpeg",          # mp3 with an ID3 tag
    b"\xff\xfb": "audio/mpeg",     # mp3 frame sync (MPEG1 Layer3)
    b"\xff\xf3": "audio/mpeg",
    b"\xff\xf2": "audio/mpeg",
    b"OggS": "audio/ogg",          # ogg / opus / vorbis
    b"fLaC": "audio/flac",         # flac
    b"RIFF": "audio/wav",          # wav (checked again for "WAVE" below)
    b"\x00\x00\x00\x20ftyp": "audio/mp4",   # m4a / aac in mp4 container
    b"\x00\x00\x00\x18ftyp": "audio/mp4",
    b"\x00\x00\x00\x1cftyp": "audio/mp4",
    b"ADIF": "audio/aac",          # raw AAC
}

# Accepted canonical types (used for the final allow-list decision).
ACCEPTED_TYPES = {
    "audio/mpeg",
    "audio/ogg",
    "audio/flac",
    "audio/wav",
    "audio/wav;",  # not used but kept for clarity
    "audio/mp4",
    "audio/aac",
    "audio/x-wav",
    "audio/x-m4a",
    "audio/x-aac",
}

HUMAN_TYPES_AR = {
    "audio/mpeg": "MP3",
    "audio/ogg": "OGG / OPUS",
    "audio/flac": "FLAC",
    "audio/wav": "WAV",
    "audio/mp4": "M4A",
    "audio/aac": "AAC",
}


def _sniff(path: Path) -> str | None:
    data = path.read_bytes()[:32]
    if data.startswith(b"RIFF") and data[8:12] == b"WAVE":
        return "audio/wav"
    for sig, mime in AUDIO_SIGNATURES.items():
        if data.startswith(sig):
            return mime
    return None


def detect_content_type(path: Path) -> str | None:
    """Return the detected canonical type or None if not audio."""
    return _sniff(path)


def probe_duration_seconds(path: Path) -> float | None:
    """Return audio duration in seconds using ffprobe, or None if unknown."""
    try:
        out = subprocess.run(
            [
                "ffprobe", "-v", "error",
                "-show_entries", "format=duration",
                "-of", "default=nw=1:nk=1",
                str(path),
            ],
            capture_output=True, text=True, check=True,
        )
        value = out.stdout.strip()
        if not value or value == "N/A":
            return None
        return float(value)
    except (subprocess.CalledProcessError, ValueError, FileNotFoundError):
        return None


def validate_upload(path: Path, *, is_pro: bool = False, raw_size: int | None = None) -> None:
    """Raise ValidationError with an Egyptian-Arabic message on any problem.

    The checks are:
      1. file exists and is not empty
      2. size under the limit
      3. content is a real audio container (magic bytes)
      4. duration under the limit (per tier)
    """
    # Size check (prefer the streamed size if provided to avoid re-reading).
    if raw_size is not None and raw_size == 0:
        raise ValidationError("الملف فاضي. ابعت أغنية حقيقية من تليفونك.")
    size = raw_size if raw_size is not None else path.stat().st_size
    if size == 0:
        raise ValidationError("الملف فاضي. ابعت أغنية حقيقية من تليفونك.")
    if size > settings.max_upload_bytes:
        mb = settings.max_upload_bytes // (1024 * 1024)
        raise ValidationError(
            f"الملف كبير أوي. الحد الأقصى {mb} ميجا. اختار أغنية أصغر."
        )

    # Content-type sniffing.
    ctype = _sniff(path)
    if ctype is None:
        raise ValidationError(
            "ده مش ملف صوت. ابعت أغنية (MP3، M4A، WAV، OGG، FLAC، OPUS، AAC)."
        )

    # Duration check.
    duration = probe_duration_seconds(path)
    if duration is None:
        # Could not read the file at all -> treat as corrupted.
        raise ValidationError("الملف بايظ أو مش بيفتح. جرّب تحوّله تاني أو أغنية تانية.")
    limit = settings.free_max_duration_seconds if not is_pro else settings.max_duration_seconds_pro
    if duration > limit + 1:  # small tolerance
        mins = limit // 60
        raise ValidationError(
            f"الأغنية طويلة أوي. الحد الأقصى {mins} دقيقة. "
            "نزّل نسخة Pro لو عايز أغاني أطول."
        )


class ValidationError(Exception):
    """Carries an Egyptian-Arabic, user-facing message."""

    def __init__(self, message: str):
        super().__init__(message)
        self.message = message
