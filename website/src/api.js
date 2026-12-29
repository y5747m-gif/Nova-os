// Safa API client — talks to the Python FastAPI backend.
// Upload uses XMLHttpRequest so we can show REAL upload progress.

const API_URL = (import.meta.env.VITE_API_URL || '').replace(/\/$/, '');
const PRO_TOKEN = import.meta.env.VITE_PRO_TOKEN || '';

export function apiUrl(path) {
  return `${API_URL}${path.startsWith('/') ? path : `/${path}`}`;
}

function authHeaders() {
  return PRO_TOKEN ? { Authorization: `Bearer ${PRO_TOKEN}` } : {};
}

/** Format seconds -> m:ss */
export function fmtTime(sec) {
  if (!Number.isFinite(sec) || sec < 0) return '0:00';
  const m = Math.floor(sec / 60);
  const s = Math.floor(sec % 60);
  return `${m}:${String(s).padStart(2, '0')}`;
}

/** Human-readable file size */
export function fmtSize(bytes) {
  if (!bytes) return '0 B';
  const units = ['B', 'KB', 'MB', 'GB'];
  let i = 0;
  let v = bytes;
  while (v >= 1024 && i < units.length - 1) {
    v /= 1024;
    i += 1;
  }
  return `${v.toFixed(v >= 10 || i === 0 ? 0 : 1)} ${units[i]}`;
}

/**
 * Upload a song with real progress.
 * onProgress(percent 0..100) is called as bytes go up.
 * Resolves with { job_id }.
 */
export function uploadSong(file, { stems = 2, wav = false, onProgress } = {}) {
  return new Promise((resolve, reject) => {
    const url = apiUrl(
      `/api/separate?stems=${stems}&wav=${wav ? 'true' : 'false'}`,
    );
    const xhr = new XMLHttpRequest();
    xhr.open('POST', url);

    if (PRO_TOKEN) xhr.setRequestHeader('Authorization', `Bearer ${PRO_TOKEN}`);

    xhr.upload.onprogress = (e) => {
      if (e.lengthComputable && onProgress) {
        onProgress(Math.round((e.loaded / e.total) * 100));
      }
    };

    xhr.onerror = () => reject(new Error('مفيش اتصال بالإنترنت. شيّك على النت وجرّب تاني.'));
    xhr.ontimeout = () => reject(new Error('الاتصال طول أوي. جرّب تاني بعد شوية.'));
    xhr.timeout = 0;

    xhr.onload = () => {
      let data = {};
      try {
        data = JSON.parse(xhr.responseText || '{}');
      } catch {
        /* ignore */
      }
      if (xhr.status >= 200 && xhr.status < 300 && data.job_id) {
        resolve(data);
        return;
      }
      if (xhr.status === 429) {
        reject(new Error('خلصت أغاني النهاردة في الخطة المجانية. استنى لبكرة أو اشترك في برو.'));
        return;
      }
      if (xhr.status === 413) {
        reject(new Error('الملف كبير أوي. الحد الأقصى ٥٠ ميجا.'));
        return;
      }
      reject(new Error(data.error || 'حصلت مشكلة في رفع الأغنية. جرّب تاني.'));
    };

    const form = new FormData();
    form.append('file', file);
    xhr.send(form);
  });
}

/**
 * Poll /api/status/{jobId} until done or error.
 * onUpdate(statusObj) is called on every poll.
 * Returns the final status object.
 */
export async function pollStatus(jobId, { onUpdate, intervalMs = 2000, signal } = {}) {
  // eslint-disable-next-line no-constant-condition
  while (true) {
    if (signal?.aborted) throw new Error('اتلغت العملية.');
    let res;
    try {
      res = await fetch(apiUrl(`/api/status/${jobId}`), {
        headers: authHeaders(),
        signal,
      });
    } catch {
      throw new Error('الاتصال بالسيرفر قطع. شيّك على النت.');
    }
    if (!res.ok) {
      let data = {};
      try {
        data = await res.json();
      } catch {
        /* ignore */
      }
      throw new Error(data.error || 'مقدرتش أجيب حالة الأغنية. جرّب تاني.');
    }
    const data = await res.json();
    onUpdate?.(data);
    if (data.status === 'done' || data.status === 'error') return data;
    await new Promise((r) => setTimeout(r, intervalMs));
  }
}

/** Get free-tier limits + remaining quota. */
export async function getLimits() {
  const res = await fetch(apiUrl('/api/limits'), { headers: authHeaders() });
  if (!res.ok) throw new Error('limits failed');
  return res.json();
}

/** Download URL for a result kind: vocals | music | stem/drums ... */
export function downloadUrl(jobId, kind) {
  return apiUrl(`/api/download/${jobId}/${kind}`);
}

/** Fetch a result audio as a Blob (for saving into IndexedDB library). */
export async function fetchAudioBlob(url) {
  const res = await fetch(url, { headers: authHeaders() });
  if (!res.ok) throw new Error('download failed');
  return res.blob();
}

/** Read embedded cover art + duration from an audio File (best-effort). */
export function probeAudioFile(file) {
  return new Promise((resolve) => {
    const url = URL.createObjectURL(file);
    const audio = new Audio();
    audio.preload = 'metadata';
    audio.src = url;
    const done = (duration) => {
      URL.revokeObjectURL(url);
      resolve({ duration: Number.isFinite(duration) ? duration : 0 });
    };
    audio.onloadedmetadata = () => done(audio.duration);
    audio.onerror = () => done(0);
    // Safety: never hang the UI.
    setTimeout(() => done(audio.duration || 0), 2500);
  });
}

/** Extract embedded cover art (ID3 APIC) from an MP3 File, best-effort. */
export async function extractCoverArt(file) {
  try {
    const buf = await file.slice(0, 2 * 1024 * 1024).arrayBuffer();
    const bytes = new Uint8Array(buf);
    // ID3v2 header
    if (!(bytes[0] === 0x49 && bytes[1] === 0x44 && bytes[2] === 0x33)) return null;
    const size =
      ((bytes[6] & 0x7f) << 21) |
      ((bytes[7] & 0x7f) << 14) |
      ((bytes[8] & 0x7f) << 7) |
      (bytes[9] & 0x7f);
    let offset = 10;
    // Extended header flag
    if (bytes[5] & 0x40) offset += 10;

    while (offset + 10 <= Math.min(size + 10, bytes.length)) {
      const frameId = String.fromCharCode(...bytes.slice(offset, offset + 4));
      const frameSize =
        (bytes[offset + 4] << 24) |
        (bytes[offset + 5] << 16) |
        (bytes[offset + 6] << 8) |
        bytes[offset + 7];
      if (frameSize <= 0) break;
      if (frameId === 'APIC') {
        const start = offset + 10;
        // encoding byte, then mime string null-terminated, then picture type,
        // then description null-terminated → image data follows.
        let p = start + 1;
        const readCString = () => {
          while (p < bytes.length && bytes[p] !== 0) p += 1;
          p += 1; // skip null
        };
        readCString(); // mime
        p += 1; // picture type
        readCString(); // description
        const img = bytes.slice(p, start + frameSize);
        if (img.length > 100) {
          const blob = new Blob([img], { type: 'image/jpeg' });
          return URL.createObjectURL(blob);
        }
        return null;
      }
      offset += 10 + frameSize;
    }
    return null;
  } catch {
    return null;
  }
}
