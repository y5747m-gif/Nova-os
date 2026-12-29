"""AI stem separation.

Primary engine : Demucs (htdemucs, 4-stem neural model).
Fallback engine : Spleeter 2-stems (vocals / accompaniment) when Demucs is
                  unavailable or fails — clearly the *lite* path.

We do NOT use center-channel / equalizer tricks: this is real source
separation, which is why it needs server-side compute and shows progress.

The function is deliberately written around ``subprocess`` (as in the brief)
so it runs in any environment where ``demucs``/``ffmpeg`` are on PATH.
"""
from __future__ import annotations

import json
import re
import shutil
import subprocess
import tempfile
import time
from pathlib import Path
from typing import Callable, Optional

from .config import settings

ProgressCb = Callable[[str, int, Optional[str]], None]

_STEM_NAMES = ["vocals", "drums", "bass", "other"]

# Matches Demucs' progress lines, e.g. "Separating track ... 42.50%"
_PCT_RE = re.compile(r"([0-9]+(?:\.[0-9]+)?)\s*%")
_MP3_RE = re.compile(r"\.mp3$", re.IGNORECASE)


def _run(cmd, *, on_progress=None, progress_range=(12, 85)):
    """Run ``cmd``; stream stderr and feed any % into ``on_progress``."""
    lo, hi = progress_range
    last_pct = lo
    proc = subprocess.Popen(
        cmd,
        stdout=subprocess.PIPE,
        stderr=subprocess.PIPE,
        text=True,
        bufsize=1,
    )
    assert proc.stderr is not None
    for line in proc.stderr:
        m = _PCT_RE.search(line)
        if m:
            pct = float(m.group(1))
            mapped = int(lo + (hi - lo) * (pct / 100.0))
            last_pct = max(last_pct, mapped)
            if on_progress:
                on_progress("separate", last_pct)
    proc.wait()
    if proc.returncode != 0:
        raise subprocess.CalledProcessError(proc.returncode, cmd)
    return last_pct


def _have(cmd: str) -> bool:
    return shutil.which(cmd) is not None


def _ffmpeg_normalize(input_path: Path, wav_path: Path) -> None:
    subprocess.run(
        [
            "ffmpeg", "-y", "-i", str(input_path),
            "-ar", str(settings.sample_rate), "-ac", "2",
            "-hide_banner", "-loglevel", "error",
            str(wav_path),
        ],
        check=True,
    )


def _ffmpeg_export(wav_path: Path, out_path: Path, *, to_wav: bool = False) -> None:
    if to_wav:
        subprocess.run(
            ["ffmpeg", "-y", "-i", str(wav_path),
             "-hide_banner", "-loglevel", "error",
             str(out_path)],
            check=True,
        )
    else:
        subprocess.run(
            [
                "ffmpeg", "-y", "-i", str(wav_path),
                "-codec:a", "libmp3lame", "-b:a", settings.mp3_bitrate,
                "-hide_banner", "-loglevel", "error",
                str(out_path),
            ],
            check=True,
        )


def _mix_stems(base_dir: Path, stem_names: list[str], out_wav: Path) -> None:
    """Mix several stems into one file (used to build 'music' / 'no_vocals')."""
    inputs = []
    for name in stem_names:
        p = base_dir / f"{name}.wav"
        if p.exists():
            inputs.append(str(p))
    if not inputs:
        raise RuntimeError("no stems to mix")
    cmd = ["ffmpeg", "-y"]
    for inp in inputs:
        cmd += ["-i", inp]
    # Equal-weight mix of all provided inputs.
    cmd += ["-filter_complex", f"amix=inputs={len(inputs)}:normalize=0",
            "-ac", "2", "-ar", str(settings.sample_rate),
            "-hide_banner", "-loglevel", "error", str(out_wav)]
    subprocess.run(cmd, check=True)


def _run_demucs(wav_path: Path, out_dir: Path, *, two_stems: bool, model: str,
                on_progress=None) -> Path:
    """Run Demucs. Returns the model output directory."""
    cmd = ["python", "-m", "demucs", "-n", model, "-o", str(out_dir)]
    if two_stems:
        cmd += ["--two-stems=vocals"]
    cmd += [str(wav_path)]
    _run(cmd, on_progress=on_progress, progress_range=(12, 85))
    # Demucs writes to: out_dir/<model>/<track_name>/...  (track_name = "input")
    return out_dir / model / "input"


def _run_spleeter(wav_path: Path, out_dir: Path, on_progress=None) -> Path:
    """Fallback: Spleeter 2-stems (vocals + accompaniment)."""
    # Spleeter writes to: out_dir/<track_name>/vocals.wav + accompaniment.wav
    if on_progress:
        on_progress("separate", 20)
    subprocess.run(
        [
            "spleeter", "separate",
            "-p", "spleeter:2stems",
            "-o", str(out_dir),
            str(wav_path),
        ],
        check=True,
    )
    if on_progress:
        on_progress("separate", 80)
    return out_dir / "input"


def run_separation(
    job_id: str,
    input_path: str,
    *,
    stems: int = 2,
    wav: bool = False,
    pro: bool = False,
    on_progress: Optional[ProgressCb] = None,
) -> dict:
    """Separate ``input_path`` and produce downloadable results.

    Returns a dict with absolute file paths: vocals, music, and (if stems==4)
    a ``stems`` dict of the four individual stems.
    """
    input_path = Path(input_path)
    out_dir = settings.jobs_dir / job_id
    out_dir.mkdir(parents=True, exist_ok=True)
    wav_path = out_dir / "input.wav"

    def prog(stage: str, pct: int, err: Optional[str] = None):
        if on_progress:
            on_progress(stage, pct, err)

    # 1) Normalize to a known WAV so Demucs/Spleeter always get clean input.
    prog("normalize", 8)
    if not _have("ffmpeg"):
        raise RuntimeError("ffmpeg غير متوفر على السيرفر. كلم الدعم.")
    _ffmpeg_normalize(input_path, wav_path)

    # 2) Separation (Demucs primary, Spleeter fallback).
    use_demucs = settings.primary_engine == "demucs" and _have("demucs")
    base: Optional[Path] = None
    used_fallback = False
    if use_demucs:
        try:
            base = _run_demucs(
                wav_path, out_dir, two_stems=(stems == 2),
                model=settings.demucs_model, on_progress=on_progress,
            )
        except Exception:
            base = None  # fall through to Spleeter

    if base is None or not (base / "vocals.wav").exists():
        # Fallback path (Spleeter 2-stems only — no 4-stem here).
        if not _have("spleeter"):
            raise RuntimeError(
                "مفيش محرك فصل شغّال على السيرفر دلوقتي (Demucs ولا Spleeter). "
                "جرب بعدين أو كلم الدعم."
            )
        used_fallback = True
        spleeter_dir = _run_spleeter(wav_path, out_dir, on_progress=on_progress)
        base = spleeter_dir
        # Spleeter names: vocals.wav + accompaniment.wav.
        # Map accompaniment -> no_vocals for uniform downstream handling.
        accomp = spleeter_dir / "accompaniment.wav"
        if accomp.exists():
            shutil.copy(accomp, spleeter_dir / "no_vocals.wav")

    assert base is not None
    prog("export", 88)

    # 3) Build the two main outputs: vocals-only and music-only.
    vocals_wav = base / "vocals.wav"
    result: dict = {}

    if stems == 4 and not used_fallback:
        # Re-run full-stem mixing for the "music" track from drums/bass/other,
        # and export each stem individually.
        music_wav = out_dir / "music_raw.wav"
        _mix_stems(base, ["drums", "bass", "other"], music_wav)
        stem_files: dict[str, Path] = {}
        for name in _STEM_NAMES:
            src = base / f"{name}.wav"
            if not src.exists():
                continue
            mp3 = out_dir / f"stem_{name}.mp3"
            _ffmpeg_export(src, mp3)
            stem_files[name] = mp3
            if wav:
                w = out_dir / f"stem_{name}.wav"
                _ffmpeg_export(src, w, to_wav=True)
                stem_files[name + "_wav"] = w
        result["stems"] = {k: str(v) for k, v in stem_files.items()}
        # vocals + music as the main two outputs.
        vocals_out = out_dir / "vocals.mp3"
        music_out = out_dir / "music.mp3"
        _ffmpeg_export(vocals_wav, vocals_out)
        _ffmpeg_export(music_wav, music_out)
        if wav:
            vocals_wav_out = out_dir / "vocals.wav"
            music_wav_out = out_dir / "music.wav"
            _ffmpeg_export(vocals_wav, vocals_wav_out, to_wav=True)
            _ffmpeg_export(music_wav, music_wav_out, to_wav=True)
            result["wav"] = {
                "vocals": str(vocals_wav_out),
                "music": str(music_wav_out),
            }
        result["vocals"] = str(vocals_out)
        result["music"] = str(music_out)
        prog("export", 96)
    else:
        # Two-stem mode (Demucs --two-stems or Spleeter fallback).
        no_vocals_wav = base / "no_vocals.wav"
        if not no_vocals_wav.exists():
            # Defensive: if only stems present, mix the non-vocal ones.
            present = [n for n in _STEM_NAMES if (base / f"{n}.wav").exists() and n != "vocals"]
            if present:
                no_vocals_wav = out_dir / "no_vocals.wav"
                _mix_stems(base, present, no_vocals_wav)
        vocals_out = out_dir / "vocals.mp3"
        music_out = out_dir / "music.mp3"
        _ffmpeg_export(vocals_wav, vocals_out)
        if no_vocals_wav.exists():
            _ffmpeg_export(no_vocals_wav, music_out)
        if wav:
            wav_map: dict[str, str] = {}
            vocals_wav_out = out_dir / "vocals.wav"
            _ffmpeg_export(vocals_wav, vocals_wav_out, to_wav=True)
            wav_map["vocals"] = str(vocals_wav_out)
            if no_vocals_wav.exists():
                music_wav_out = out_dir / "music.wav"
                _ffmpeg_export(no_vocals_wav, music_wav_out, to_wav=True)
                wav_map["music"] = str(music_wav_out)
            result["wav"] = wav_map
        result["vocals"] = str(vocals_out)
        result["music"] = str(music_out)
        prog("export", 96)

    if used_fallback:
        # Honest signal for the frontend (shows "وضع احتياطي - جودة أقل").
        result["engine"] = "spleeter"
    else:
        result["engine"] = "demucs"

    prog("done", 100)
    return result
