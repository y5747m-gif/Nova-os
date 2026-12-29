"""Anonymous rate limiting for the free tier (no account required).

Free users get ``SAFA_FREE_DAILY`` songs per day (default 3) and a shorter
max duration. Pro users (identified by a bearer token) skip these limits.

The counter is a tiny JSON file keyed by day + IP so it survives restarts on
a single instance. For multi-instance deployments swap this for Redis — the
public ``RateLimiter.check()`` shape stays identical.
"""
from __future__ import annotations

import time
from pathlib import Path
from typing import Optional

from .config import settings

_COUNTER_FILE = settings.temp_dir / "ratelimit.json"
_lock_path = settings.temp_dir / "ratelimit.lock"


class RateLimitResult:
    def __init__(self, allowed: bool, remaining: int, message: Optional[str] = None):
        self.allowed = allowed
        self.remaining = remaining
        self.message = message


class RateLimiter:
    def __init__(self, file_path: Path = _COUNTER_FILE):
        self.file_path = file_path
        self._lock = _make_lock()

    def _load(self) -> dict:
        try:
            import json
            return json.loads(self.file_path.read_text("utf-8"))
        except (FileNotFoundError, ValueError):
            return {}

    def _save(self, data: dict) -> None:
        import json
        self.file_path.write_text(json.dumps(data, ensure_ascii=False), "utf-8")

    def _today(self) -> str:
        return time.strftime("%Y-%m-%d", time.localtime())

    def check(self, ip: str, *, is_pro: bool = False) -> RateLimitResult:
        if is_pro:
            return RateLimitResult(allowed=True, remaining=-1)
        with self._lock:
            data = self._load()
            day = self._today()
            bucket = data.setdefault(ip, {})
            # Reset the counter if it's a new day.
            if bucket.get("day") != day:
                bucket["day"] = day
                bucket["count"] = 0
            used = int(bucket.get("count", 0))
            limit = settings.free_daily_limit
            if used >= limit:
                remaining = 0
                data[ip] = bucket
                self._save(data)
                return RateLimitResult(
                    allowed=False,
                    remaining=0,
                    message=(
                        f"وصلت للحد المجاني النهاردة ({limit} أغاني). "
                        "ارجع بكرة أو نزّل نسخة Pro عشان بلا حدود."
                    ),
                )
            remaining = limit - used - 1
            bucket["count"] = used + 1
            data[ip] = bucket
            self._save(data)
            return RateLimitResult(allowed=True, remaining=remaining)

    def remaining_for(self, ip: str) -> int:
        with self._lock:
            data = self._load()
            bucket = data.get(ip)
            if not bucket or bucket.get("day") != self._today():
                return settings.free_daily_limit
            return max(0, settings.free_daily_limit - int(bucket.get("count", 0)))


def _make_lock():
    try:
        import filelock
        return filelock.FileLock(str(_lock_path))
    except Exception:  # noqa: BLE001
        # Fallback to a threading lock if filelock isn't installed.
        import threading
        return threading.Lock()


ratelimiter = RateLimiter()
