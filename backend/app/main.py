"""Safa - صَفا | مزيل الموسيقى — FastAPI backend.

Endpoints
---------
POST /api/separate
    Upload a song -> starts background separation -> returns {job_id}.

GET  /api/status/{job_id}
    Returns status, progress %, current stage (Arabic label), queue position,
    result URLs, or error message.

GET  /api/download/{job_id}/{kind}
    Streams the result. kind in {vocals, music, stem/<name>}.

GET  /api/limits
    Free-tier limits and remaining quota for the caller's IP.

GET  /api/health
    Liveness probe.
"""
from __future__ import annotations

import os
import shutil
from pathlib import Path

from fastapi import FastAPI, File, UploadFile, Request, HTTPException
from fastapi.middleware.cors import CORSMiddleware
from fastapi.responses import FileResponse, JSONResponse

from .config import settings
from . import jobs
from .jobs import manager, serialize_result_for_client, Stage, start_cleanup_loop
from . import separation
from .ratelimit import ratelimiter
from .validation import validate_upload, ValidationError

app = FastAPI(
    title="Safa API",
    description="صَفا — مزيل الموسيقى. AI stem separation backend.",
    version="1.0.0",
)

app.add_middleware(
    CORSMiddleware,
    allow_origins=settings.allowed_origins,
    allow_credentials=True,
    allow_methods=["*"],
    allow_headers=["*"],
)

# Start background maintenance (expired-job purge).
_cleanup_thread = start_cleanup_loop()


# ---------------------------------------------------------------------------
# Helpers
# ---------------------------------------------------------------------------
def client_ip(request: Request) -> str:
    fwd = request.headers.get("x-forwarded-for")
    if fwd:
        return fwd.split(",")[0].strip()
    return request.client.host if request.client else "unknown"


def is_pro(request: Request) -> bool:
    """Pro tier when a valid bearer token is supplied."""
    auth = request.headers.get("authorization", "")
    token = os.environ.get("SAFA_PRO_TOKEN")
    if not token:
        return False
    return auth.lower().startswith("bearer ") and auth.split(" ", 1)[1] == token


def _save_upload(file: UploadFile, job_id: str) -> Path:
    out_dir = settings.jobs_dir / job_id
    out_dir.mkdir(parents=True, exist_ok=True)
    # Keep a short, safe extension-free base name.
    dest = out_dir / "input_upload"
    with dest.open("wb") as f:
        shutil.copyfileobj(file.file, f)
    return dest


# ---------------------------------------------------------------------------
# Routes
# ---------------------------------------------------------------------------
@app.get("/api/health")
def health():
    return {"status": "ok", "engine": settings.primary_engine}


@app.get("/api/limits")
def limits(request: Request):
    pro = is_pro(request)
    return {
        "free_daily": settings.free_daily_limit,
        "free_max_duration_sec": settings.free_max_duration_seconds,
        "pro_max_duration_sec": settings.max_duration_seconds_pro,
        "max_upload_mb": settings.max_upload_bytes // (1024 * 1024),
        "is_pro": pro,
        "remaining": None if pro else ratelimiter.remaining_for(client_ip(request)),
    }


@app.post("/api/separate")
async def separate(request: Request, file: UploadFile = File(...)):
    ip = client_ip(request)
    pro = is_pro(request)

    # Size guard before we even write to disk.
    if file.size is not None and file.size > settings.max_upload_bytes:
        mb = settings.max_upload_bytes // (1024 * 1024)
        raise HTTPException(
            status_code=413,
            detail=f"الملف كبير أوي. الحد الأقصى {mb} ميجا.",
        )

    # Create the job record first.
    job = manager.create()

    # Persist the upload, then validate on disk (content + duration).
    try:
        saved = _save_upload(file, job.job_id)
    except Exception as exc:  # noqa: BLE001
        manager.set_error(job.job_id, "مقدرتش أحفظ الملف. جرّب تاني.")
        raise HTTPException(status_code=500, detail="upload failed") from exc

    try:
        validate_upload(saved, is_pro=pro, raw_size=file.size)
    except ValidationError as e:
        # Clean up the partial upload and report honestly.
        shutil.rmtree(settings.jobs_dir / job.job_id, ignore_errors=True)
        manager.remove(job.job_id)
        raise HTTPException(status_code=400, detail=e.message)

    # Rate limit (free tier only) — consumed only AFTER the file is proven
    # to be valid audio, so a mistaken/corrupt upload never burns quota.
    rl = ratelimiter.check(ip, is_pro=pro)
    if not rl.allowed:
        shutil.rmtree(settings.jobs_dir / job.job_id, ignore_errors=True)
        manager.remove(job.job_id)
        raise HTTPException(status_code=429, detail=rl.message)

    # Decide advanced options.
    stems = int(request.query_params.get("stems", "2"))
    stems = 4 if (stems == 4 and pro) else 2
    want_wav = request.query_params.get("wav", "false").lower() in {"1", "true", "yes"}
    want_wav = bool(want_wav and pro)  # WAV export is a Pro feature.

    def task():
        try:
            result = separation.run_separation(
                job.job_id,
                str(saved),
                stems=stems,
                wav=want_wav,
                pro=pro,
                on_progress=lambda stage, pct, err=None: manager.set_progress(
                    job.job_id, Stage(stage), pct, err
                ),
            )
            manager.set_result(job.job_id, result)
        except ValidationError as e:
            manager.set_error(job.job_id, e.message)
        except Exception as e:  # noqa: BLE001
            msg = str(e) or "حصلت مشكلة في فصل الصوت. جرّب أغنية تانية."
            # Friendly message for the common "server busy" case.
            manager.set_error(job.job_id, "السيرفر مشغول دلوقتي. حاول تاني بعد شوية.")

    manager.enqueue(job.job_id, task)
    return JSONResponse({"job_id": job.job_id, "status": "queued"})


@app.get("/api/status/{job_id}")
def status(job_id: str, request: Request):
    job = manager.get(job_id)
    if job is None:
        raise HTTPException(status_code=404, detail="مفيش أغنية بكود ده.")
    base_url = str(request.base_url).rstrip("/")
    result = serialize_result_for_client(job, base_url) if job.status == "done" else {}
    if job.result.get("engine"):
        result["engine"] = job.result["engine"]
    return JSONResponse(
        {
            **job.to_dict(),
            "result": result,
        }
    )


@app.get("/api/download/{job_id}/{kind}")
def download(job_id: str, kind: str):
    job = manager.get(job_id)
    if job is None or job.status != "done":
        raise HTTPException(status_code=404, detail="النتيجة لسه مجهّزةش أو انتهت صلاحيتها.")

    result = job.result
    if kind in ("vocals", "music"):
        path = result.get(kind)
    elif kind in ("vocals_wav", "music_wav"):
        path = result.get("wav", {}).get(kind.removesuffix("_wav"))
    elif kind.startswith("stem/"):
        name = kind.split("/", 1)[1]
        path = result.get("stems", {}).get(name)
    else:
        raise HTTPException(status_code=400, detail="نوع تنزيل غلط.")

    if not path or not Path(path).exists():
        raise HTTPException(status_code=404, detail="الملف مش موجود.")

    p = Path(path)
    media = "audio/mpeg" if p.suffix.lower() == ".mp3" else "audio/wav"
    filename = f"safa_{kind.replace('/', '_')}{p.suffix}"
    return FileResponse(p, media_type=media, filename=filename)


@app.exception_handler(HTTPException)
async def http_exc_handler(request: Request, exc: HTTPException):
    # Always return the Egyptian-Arabic message in a consistent shape.
    return JSONResponse(status_code=exc.status_code, content={"error": exc.detail})


if __name__ == "__main__":
    import uvicorn

    uvicorn.run("app.main:app", host="0.0.0.0", port=8000, reload=False)
