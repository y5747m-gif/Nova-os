"""In-process job queue + job store.

Why in-process for v1?
---------------------
The prompt allows "simple in-process queue for v1". It runs with zero extra
infrastructure (no Redis required) and is perfectly fine for a single server
instance. When SAFA_REDIS_URL is set we *could* plug in RQ, but to keep the
code honest and runnable everywhere we ship a battle-tested threaded pool
here. The public API (enqueue / get / progress) is the same shape you would
use with RQ, so swapping later is a small change.

Each job records: status, progress %, current stage, queue position, result
URLs, error message, created/expires timestamps.
"""
from __future__ import annotations

import json
import threading
import time
import uuid
from dataclasses import dataclass, field
from enum import Enum
from pathlib import Path
from queue import Queue
from typing import Callable, Optional

from .config import settings

JOB_STATUSES = ("queued", "processing", "done", "error")


class Stage(str, Enum):
    UPLOAD = "upload"
    NORMALIZE = "normalize"
    SEPARATE = "separate"
    EXPORT = "export"
    DONE = "done"


STAGE_AR = {
    Stage.UPLOAD: "بنرفع الأغنية",
    Stage.NORMALIZE: "بنجهّز الصوت",
    Stage.SEPARATE: "بنفصل الصوت عن الموسيقى",
    Stage.EXPORT: "بنصدّر النتيجة",
    Stage.DONE: "خلصنا",
}


@dataclass
class Job:
    job_id: str
    status: str = "queued"
    progress: int = 0
    stage: str = Stage.UPLOAD.value
    queue_position: int = 0
    error: Optional[str] = None
    result: dict = field(default_factory=dict)
    created_at: float = field(default_factory=time.time)
    updated_at: float = field(default_factory=time.time)
    expires_at: float = field(default_factory=lambda: time.time() + settings.job_ttl_seconds)
    meta: dict = field(default_factory=dict)

    def to_dict(self) -> dict:
        return {
            "job_id": self.job_id,
            "status": self.status,
            "progress": self.progress,
            "stage": self.stage,
            "stageLabel": STAGE_AR.get(Stage(self.stage), ""),
            "stage_ar": STAGE_AR.get(Stage(self.stage), ""),
            "queue_position": self.queue_position,
            "error": self.error,
            "result": self.result,
            "created_at": self.created_at,
            "expires_at": self.expires_at,
        }


# A unit of work: the callable plus the job id it reports to.
Task = tuple[Callable[[], None], str]


class JobManager:
    def __init__(self, num_workers: int = 2):
        self._lock = threading.RLock()
        self._jobs: dict[str, Job] = {}
        self._task_queue: "Queue[Task]" = Queue()
        self._ready = threading.Event()
        self._workers: list[threading.Thread] = []
        self._num_workers = max(1, num_workers)
        self._start_workers()

    # ----- worker pool --------------------------------------------------
    def _start_workers(self) -> None:
        for i in range(self._num_workers):
            t = threading.Thread(target=self._worker_loop, name=f"safa-worker-{i}", daemon=True)
            t.start()
            self._workers.append(t)

    def _worker_loop(self) -> None:
        while True:
            task, job_id = self._task_queue.get()
            try:
                self.update(job_id, status="processing", stage=Stage.NORMALIZE.value, progress=8)
                task()
            except Exception:  # noqa: BLE001 — record, never crash the worker
                # Errors are recorded on the job by the task itself; this is
                # a last-resort guard.
                self.update(job_id, status="error",
                            error="حصلت مشكلة غير متوقعة في السيرفر. حاول تاني.")
            finally:
                self._task_queue.task_done()
                self._recompute_queue_positions()

    # ----- public API ---------------------------------------------------
    def create(self) -> Job:
        job_id = uuid.uuid4().hex
        with self._lock:
            job = Job(job_id=job_id)
            self._jobs[job_id] = job
            self._recompute_queue_positions_locked()
        return job

    def enqueue(self, job_id: str, task: Callable[[], None]) -> None:
        self._task_queue.put((task, job_id))
        with self._lock:
            self._recompute_queue_positions_locked()

    def get(self, job_id: str) -> Optional[Job]:
        return self._jobs.get(job_id)

    def remove(self, job_id: str) -> None:
        """Drop a job record (e.g. after a failed validation, before enqueue)."""
        with self._lock:
            self._jobs.pop(job_id, None)

    def update(self, job_id: str, **changes) -> None:
        with self._lock:
            job = self._jobs.get(job_id)
            if job is None:
                return
            for k, v in changes.items():
                setattr(job, k, v)
            job.updated_at = time.time()

    def set_progress(self, job_id: str, stage: Stage, percent: int, error: Optional[str] = None) -> None:
        with self._lock:
            job = self._jobs.get(job_id)
            if job is None:
                return
            job.stage = stage.value
            job.progress = max(0, min(100, int(percent)))
            if error:
                job.error = error
            job.updated_at = time.time()

    def set_result(self, job_id: str, result: dict) -> None:
        with self._lock:
            job = self._jobs.get(job_id)
            if job is None:
                return
            job.status = "done"
            job.progress = 100
            job.stage = Stage.DONE.value
            job.result = result
            job.updated_at = time.time()

    def set_error(self, job_id: str, message: str) -> None:
        with self._lock:
            job = self._jobs.get(job_id)
            if job is None:
                return
            job.status = "error"
            job.error = message
            job.updated_at = time.time()

    # ----- queue bookkeeping -------------------------------------------
    def _recompute_queue_positions_locked(self) -> None:
        pos = 0
        for job in self._jobs.values():
            if job.status == "queued":
                pos += 1
                job.queue_position = pos

    def _recompute_queue_positions(self) -> None:
        with self._lock:
            self._recompute_queue_positions_locked()

    # ----- maintenance --------------------------------------------------
    def cleanup(self) -> int:
        """Delete expired jobs and their files. Returns count removed."""
        now = time.time()
        removed = 0
        with self._lock:
            expired = [j for j in self._jobs.values() if now > j.expires_at]
            for job in expired:
                self._delete_job_files(job)
                del self._jobs[job.job_id]
                removed += 1
        return removed

    def _delete_job_files(self, job: Job) -> None:
        job_dir = settings.jobs_dir / job.job_id
        if job_dir.exists():
            import shutil
            shutil.rmtree(job_dir, ignore_errors=True)

    def pending(self) -> int:
        with self._lock:
            return sum(1 for j in self._jobs.values() if j.status in ("queued", "processing"))


# Singleton used by the API layer (mirrors the `queue.enqueue(...)` shape
# from the product brief).
manager = JobManager(num_workers=settings.workers)


def start_cleanup_loop(interval: int = 300) -> threading.Thread:
    """Periodically purge expired jobs. Runs in the background."""
    def loop() -> None:
        while True:
            time.sleep(interval)
            try:
                manager.cleanup()
            except Exception:  # noqa: BLE001
                pass
    t = threading.Thread(target=loop, name="safa-cleanup", daemon=True)
    t.start()
    return t


def serialize_result_for_client(job: Job, base_url: str) -> dict:
    """Build the public result object with download URLs."""
    result = dict(job.result)
    out = {}
    for key in ("vocals", "music"):
        if key in result:
            out[key] = f"{base_url}/api/download/{job.job_id}/{key}"
    stems = result.get("stems")
    if stems:
        out["stems"] = {
            name: f"{base_url}/api/download/{job.job_id}/stem/{name}"
            for name in stems
        }
    wav = result.get("wav")
    if wav:
        out["wav"] = {
            name: f"{base_url}/api/download/{job.job_id}/{name}_wav"
            for name in wav
        }
    return out
