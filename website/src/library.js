// Safa "My Library" — IndexedDB storage.
// We keep the processed result audio (vocals + music) as Blobs so the user
// can re-download / re-play without re-processing, even after the server
// deletes its copy (after 1 hour).

const DB_NAME = 'safa-library';
const DB_VERSION = 1;

/** One library entry stored in the `songs` object store:
 *  {
 *    id: string,
 *    title: string,
 *    duration: number,
 *    createdAt: number,
 *    engine: string,
 *    originalName: string,
 *    vocals: Blob | null,   // vocals mp3
 *    music: Blob | null,    // music mp3
 *    stems: { drums?: Blob, bass?: Blob, other?: Blob },
 *    wav: { vocals?: Blob, music?: Blob },
 *  }
 */

function openDb() {
  return new Promise((resolve, reject) => {
    const req = indexedDB.open(DB_NAME, DB_VERSION);
    req.onupgradeneeded = () => {
      const db = req.result;
      if (!db.objectStoreNames.contains('songs')) {
        db.createObjectStore('songs', { keyPath: 'id' });
      }
    };
    req.onsuccess = () => resolve(req.result);
    req.onerror = () => reject(req.error);
  });
}

async function tx(storeNames, mode, fn) {
  const db = await openDb();
  return new Promise((resolve, reject) => {
    const t = db.transaction(storeNames, mode);
    const store = t.objectStore('songs');
    const result = fn(store);
    t.oncomplete = () => resolve(result);
    t.onerror = () => reject(t.error);
    t.onabort = () => reject(t.error);
  });
}

function requestToPromise(req) {
  return new Promise((resolve, reject) => {
    req.onsuccess = () => resolve(req.result);
    req.onerror = () => reject(req.error);
  });
}

/** Save a processed song (with its audio blobs) into the library. */
export async function saveToLibrary(entry) {
  const db = await openDb();
  return new Promise((resolve, reject) => {
    const t = db.transaction('songs', 'readwrite');
    t.objectStore('songs').put(entry);
    t.oncomplete = () => resolve(entry.id);
    t.onerror = () => reject(t.error);
  });
}

/** List all library entries (newest first). Blobs are included. */
export async function listLibrary() {
  const db = await openDb();
  return new Promise((resolve, reject) => {
    const t = db.transaction('songs', 'readonly');
    const req = t.objectStore('songs').getAll();
    req.onsuccess = () => {
      const items = req.result || [];
      items.sort((a, b) => (b.createdAt || 0) - (a.createdAt || 0));
      resolve(items);
    };
    req.onerror = () => reject(req.error);
  });
}

/** Get a single entry with blobs. */
export async function getFromLibrary(id) {
  const db = await openDb();
  return new Promise((resolve, reject) => {
    const req = db.transaction('songs', 'readonly').objectStore('songs').get(id);
    req.onsuccess = () => resolve(req.result || null);
    req.onerror = () => reject(req.error);
  });
}

/** Delete an entry. */
export async function deleteFromLibrary(id) {
  const db = await openDb();
  return new Promise((resolve, reject) => {
    const t = db.transaction('songs', 'readwrite');
    t.objectStore('songs').delete(id);
    t.oncomplete = () => resolve();
    t.onerror = () => reject(t.error);
  });
}

/** Blob -> object URL (caller should revoke when done). */
export function blobUrl(blob) {
  return blob ? URL.createObjectURL(blob) : null;
}

/** Trigger a browser download of a Blob. */
export function downloadBlob(blob, filename) {
  const url = URL.createObjectURL(blob);
  const a = document.createElement('a');
  a.href = url;
  a.download = filename;
  document.body.appendChild(a);
  a.click();
  a.remove();
  setTimeout(() => URL.revokeObjectURL(url), 4000);
}

/** Trigger a browser download of a remote URL (backend result). */
export function downloadUrl(url, filename) {
  const a = document.createElement('a');
  a.href = url;
  a.download = filename;
  document.body.appendChild(a);
  a.click();
  a.remove();
}

/** Sanitize a title for use as a filename. */
export function safeFilename(title, suffix) {
  const base = (title || 'أغنية')
    .replace(/[\\/:*?"<>|]/g, '-')
    .trim()
    .slice(0, 60) || 'أغنية';
  return `${base} - ${suffix}`;
}
