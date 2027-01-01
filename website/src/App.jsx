import React, { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import Logo from './components/Logo';
import AppearancePanel from './components/AppearancePanel';
import { AlertIcon, CheckIcon, DownloadIcon, InfoIcon, MusicNoteIcon } from './components/Icons';
import { loadAppearance, saveAppearance, applyAppearance } from './theme';
import UploadBox from './components/UploadBox';
import Processing from './components/Processing';
import Player from './components/Player';
import Library from './components/Library';
import { HowItWorks, Pricing, Faq, Footer } from './components/Sections';
import {
  uploadSong,
  pollStatus,
  getLimits,
  downloadUrl,
  fetchAudioBlob,
  probeAudioFile,
  extractCoverArt,
  fmtTime,
} from './api';
import {
  saveToLibrary,
  blobUrl,
  safeFilename,
  downloadBlob,
  getFromLibrary,
} from './library';

const MAX_BYTES = 50 * 1024 * 1024; // 50MB (backend re-validates by content)
const FREE_MAX_SEC = 5 * 60;

export default function App() {
  // --- file + options ------------------------------------------------------
  const [file, setFile] = useState(null);
  const [fileInfo, setFileInfo] = useState({ duration: 0, coverUrl: null });
  const [fileUrl, setFileUrl] = useState(null);
  const [stems, setStems] = useState(2);
  const [limits, setLimits] = useState(null);
  const isPro = !!limits?.is_pro;

  // --- job flow ------------------------------------------------------------
  const [phase, setPhase] = useState('idle'); // idle | upload | work | done | error
  const [uploadPct, setUploadPct] = useState(0);
  const [status, setStatus] = useState(null);
  const [error, setError] = useState('');
  const [result, setResult] = useState(null); // {jobId, title, engine, vocalsUrl, musicUrl, stems, wav, saved}
  const abortRef = useRef(null);

  // --- library -------------------------------------------------------------
  const [libTick, setLibTick] = useState(0);
  const [libEntry, setLibEntry] = useState(null); // entry being played from library

  // --- appearance (theme + custom photo background + transparency) -----------
  const [appearance, setAppearance] = useState(loadAppearance);
  useEffect(() => {
    applyAppearance(appearance);
    saveAppearance(appearance);
  }, [appearance]);
  const onAppearanceChange = useCallback((patch) => {
    setAppearance((a) => ({ ...a, ...patch }));
  }, []);

  useEffect(() => {
    getLimits()
      .then(setLimits)
      .catch(() => setLimits({ remaining: null, is_pro: false }));
  }, []);

  // Clean up blob URLs on unmount / file change.
  useEffect(() => {
    return () => {
      if (fileUrl) URL.revokeObjectURL(fileUrl);
    };
  }, [fileUrl]);

  const title = useMemo(() => {
    if (libEntry) return libEntry.title;
    if (result) return result.title;
    if (file) {
      const i = file.name.lastIndexOf('.');
      return i > 0 ? file.name.slice(0, i) : file.name;
    }
    return 'أغنية';
  }, [file, result, libEntry]);

  // --- file picking ----------------------------------------------------------
  const onPick = useCallback(async (f) => {
    setError('');
    setResult(null);
    setLibEntry(null);
    setPhase('idle');

    if (!f) return;
    if (f.size > MAX_BYTES) {
      setError('الملف كبير أوي. الحد الأقصى ٥٠ ميجا.');
      return;
    }
    if (!looksAudio(f)) {
      setError('الملف ده مش صوت. اختار ملف MP3 أو WAV أو أي صيغة صوت.');
      return;
    }
    if (fileUrl) URL.revokeObjectURL(fileUrl);
    if (fileInfo.coverUrl) URL.revokeObjectURL(fileInfo.coverUrl);

    setFile(f);
    setFileUrl(URL.createObjectURL(f));
    setFileInfo({ duration: 0, coverUrl: null });

    const [probe, cover] = await Promise.all([
      probeAudioFile(f).catch(() => ({ duration: 0 })),
      extractCoverArt(f).catch(() => null),
    ]);
    setFileInfo({ duration: probe.duration || 0, coverUrl: cover });
  }, [fileUrl, fileInfo.coverUrl]);

  const onReset = useCallback(() => {
    if (fileUrl) URL.revokeObjectURL(fileUrl);
    if (fileInfo.coverUrl) URL.revokeObjectURL(fileInfo.coverUrl);
    setFile(null);
    setFileUrl(null);
    setFileInfo({ duration: 0, coverUrl: null });
  }, [fileUrl, fileInfo.coverUrl]);

  // --- start separation ------------------------------------------------------
  const onStart = useCallback(async () => {
    if (!file) return;
    const dur = fileInfo.duration || 0;

    // Honest client-side guards (server enforces authoritatively).
    if (!isPro && dur > FREE_MAX_SEC && dur > 0) {
      setError('الأغنية أطول من ٥ دقايق — ده حد الخطة المجانية. قصّر المقطع أو اشترك في برو (لحد ١٠ دقايق).');
      return;
    }
    if (dur > 600) {
      setError('الأغنية أطول من ١٠ دقايق — ده أقصى طول نقدر نعالجه.');
      return;
    }

    setError('');
    setResult(null);
    setLibEntry(null);
    setUploadPct(0);
    setStatus(null);
    setPhase('upload');
    abortRef.current = new AbortController();

    try {
      const { job_id } = await uploadSong(file, {
        stems,
        wav: isPro,
        onProgress: (pct) => setUploadPct(pct),
      });
      setPhase('work');

      const final = await pollStatus(job_id, {
        signal: abortRef.current.signal,
        onUpdate: (s) => setStatus(s),
      });

      if (final.status === 'error') {
        throw new Error(final.error || 'السيرفر مشغول دلوقتي. حاول تاني بعد شوية.');
      }

      const res = final.result || {};
      const jobId = job_id;
      const urls = {
        vocals: res.vocals ? absolute(res.vocals) : downloadUrl(jobId, 'vocals'),
        music: res.music ? absolute(res.music) : downloadUrl(jobId, 'music'),
        stems: Object.fromEntries(
          Object.entries(res.stems || {}).map(([k, v]) => [k, absolute(v)]),
        ),
        wav: Object.fromEntries(
          Object.entries(res.wav || {}).map(([k, v]) => [k, absolute(v)]),
        ),
      };

      setResult({
        jobId,
        title,
        engine: res.engine || final.result?.engine || '',
        vocalsUrl: urls.vocals,
        musicUrl: urls.music,
        stems: urls.stems,
        wav: urls.wav,
        saved: false,
      });
      setPhase('done');

      // Save into the browser library so re-download works without
      // re-processing (server copy is deleted after 1 hour).
      try {
        const [vocalsBlob, musicBlob] = await Promise.all([
          fetchAudioBlob(urls.vocals).catch(() => null),
          fetchAudioBlob(urls.music).catch(() => null),
        ]);
        const stemBlobs = {};
        for (const [k, v] of Object.entries(urls.stems)) {
          stemBlobs[k] = await fetchAudioBlob(v).catch(() => null);
        }
        await saveToLibrary({
          id: jobId,
          title,
          duration: dur,
          createdAt: Date.now(),
          engine: res.engine || '',
          originalName: file.name,
          vocals: vocalsBlob,
          music: musicBlob,
          stems: stemBlobs,
          wav: {},
        });
        setResult((r) => (r ? { ...r, saved: true } : r));
        setLibTick((t) => t + 1);
      } catch {
        /* library save is best-effort; downloads still work via server URLs */
      }

      // Refresh remaining quota.
      getLimits().then(setLimits).catch(() => {});
    } catch (e) {
      if (abortRef.current?.signal.aborted) {
        setPhase('idle');
        return;
      }
      setError(e.message || 'حصلت مشكلة. جرّب تاني.');
      setPhase('error');
    }
  }, [file, fileInfo.duration, isPro, stems, title]);

  const onCancel = useCallback(() => {
    abortRef.current?.abort();
    setPhase('idle');
    setStatus(null);
    setUploadPct(0);
  }, []);

  // --- downloads from the player ---------------------------------------------
  const handlePlayerDownload = useCallback(
    async (kind, url, filename) => {
      // Prefer the library blob if we have one (works offline / after expiry).
      const entryId = result?.jobId || libEntry?.id;
      if (entryId) {
        try {
          const entry = await getFromLibrary(entryId);
          if (entry) {
            const blob =
              kind === 'vocals'
                ? entry.vocals
                : kind === 'music'
                  ? entry.music
                  : kind.startsWith('stem_')
                    ? entry.stems?.[kind.slice(5)]
                    : null;
            if (blob) {
              downloadBlob(blob, filename);
              return;
            }
          }
        } catch {
          /* fall through to URL download */
        }
      }
      const a = document.createElement('a');
      a.href = url;
      a.download = filename;
      document.body.appendChild(a);
      a.click();
      a.remove();
    },
    [result, libEntry],
  );

  // --- library playback --------------------------------------------------------
  const playFromLibrary = useCallback((entry) => {
    setResult(null);
    setLibEntry(entry);
    setPhase('done');
    document.getElementById('player')?.scrollIntoView({ behavior: 'smooth', block: 'center' });
  }, []);

  const busy = phase === 'upload' || phase === 'work';

  const playerUrls = useMemo(() => {
    if (libEntry) {
      return {
        originalUrl: fileUrl, // original file still loaded if same session
        vocalsUrl: blobUrl(libEntry.vocals),
        musicUrl: blobUrl(libEntry.music),
        stems: Object.fromEntries(
          Object.entries(libEntry.stems || {})
            .filter(([, v]) => v)
            .map(([k, v]) => [k, blobUrl(v)]),
        ),
        wav: {},
        engine: libEntry.engine,
      };
    }
    if (result) {
      return {
        originalUrl: fileUrl,
        vocalsUrl: result.vocalsUrl,
        musicUrl: result.musicUrl,
        stems: result.stems,
        wav: result.wav,
        engine: result.engine,
      };
    }
    return null;
  }, [libEntry, result, fileUrl]);

  return (
    <div className="min-h-screen flex flex-col">
      {/* App-wide background: user's photo (dim/blur sliders) or theme gradient */}
      <div className="app-bg" aria-hidden="true">
        {appearance.wallpaper && <img src={appearance.wallpaper} alt="" />}
        <div className="app-bg-dim" />
      </div>

      {/* Header */}
      <header
        className="sticky top-0 z-40 backdrop-blur-md border-b border-white/10"
        style={{ backgroundColor: 'rgb(var(--deep-rgb) / var(--surface-alpha))' }}
      >
        <div className="max-w-6xl mx-auto px-4 py-3 flex items-center justify-between">
          <a href="#top" aria-label="صَفا — الرئيسية">
            <Logo />
          </a>
          <nav className="hidden sm:flex items-center gap-5 font-bold text-white/75">
            <a className="hover:text-gold-400 transition" href="#upload">افصل أغنية</a>
            <a className="hover:text-gold-400 transition" href="#library">مكتبتي</a>
            <a className="hover:text-gold-400 transition" href="#pricing">الأسعار</a>
            <a className="hover:text-gold-400 transition" href="#faq">الأسئلة الشائعة</a>
          </nav>
          <div className="flex items-center gap-2">
            <AppearancePanel appearance={appearance} onChange={onAppearanceChange} />
            <a
              href="/SoundASO.apk"
              download
              className="btn-gold rounded-xl px-3.5 py-2.5 font-black text-sm flex items-center gap-2"
              aria-label="حمّل مشغّل Sound ASO للأندرويد (APK، بدون فصل صوت)"
            >
              <DownloadIcon className="w-4 h-4" />
              <span className="hidden sm:inline">حمّل التطبيق</span>
            </a>
          </div>
        </div>
      </header>

      <main id="top" className="flex-1 w-full max-w-6xl mx-auto px-4 pb-16">
        {/* Hero */}
        <section className="text-center pt-10 pb-8">
          <div className="inline-block mb-4">
            <Logo size={84} withText={false} />
          </div>
          <h1 className="text-4xl sm:text-6xl font-black leading-tight">
            مشغّل موسيقى يشبهك
            <span className="block text-gold-gradient mt-1">خلفية من صورتك • صوت على ذوقك</span>
          </h1>
          <p className="mt-4 text-lg sm:text-xl text-white/65 font-semibold max-w-2xl mx-auto leading-relaxed">
            شغّل أغانيك، حط صورتك خلفية للمشغّل، واسمع بصوت مضبوط على مزاجك.
            ومن هنا على الموقع، مع <b className="text-gold-400">صَفا</b> تقدر تشيل الموسيقى من أي أغنية:
            <b className="text-white"> الصوت بس</b> و<b className="text-white"> الموسيقى بس</b> —
            واسمع الفرق بنفسك لحظة بلحظة.
          </p>
          <div className="mt-6 flex items-end justify-center gap-1.5 h-14" aria-hidden="true">
            {[16, 30, 44, 24, 52, 34, 18, 42, 28, 48, 22, 38, 14, 32, 20].map((h, i) => (
              <span
                key={i}
                className={`wave-bar ${i % 3 === 0 ? 'gold' : ''}`}
                style={{
                  width: 6,
                  height: h,
                  animation: `wave ${0.9 + (i % 5) * 0.15}s ease-in-out ${i * 0.08}s infinite`,
                }}
              />
            ))}
          </div>
          <p className="mt-4 text-sm font-bold text-sea-300">
            ملفاتك بتتمسح من السيرفر بعد ساعة · من غير حساب · الفصل الحقيقي بياخد دقايق (وبنوريك التقدم)
          </p>
          <div className="mt-7 flex flex-wrap items-center justify-center gap-x-4 gap-y-3">
            <a
              href="/SoundASO.apk"
              download
              className="btn-gold rounded-2xl px-7 py-3.5 font-black text-base flex items-center gap-2.5"
            >
              <DownloadIcon className="w-5 h-5" />
              حمّل تطبيق الأندرويد
            </a>
            <span className="text-sm font-bold text-white/50">
              APK مشغّل موسيقى فقط؛ الفصل متاح من الموقع، مش من التطبيق
            </span>
          </div>
        </section>

        {/* Upload / processing / result */}
        <section id="upload" className="scroll-mt-24 max-w-3xl mx-auto">
          {phase === 'upload' || phase === 'work' ? (
            <Processing
              phase={phase}
              uploadPct={uploadPct}
              status={status}
              title={title}
              onCancel={onCancel}
            />
          ) : phase === 'done' && playerUrls ? (
            <div id="player" className="scroll-mt-24">
              <Player
                title={title}
                engine={playerUrls.engine}
                originalUrl={playerUrls.originalUrl}
                vocalsUrl={playerUrls.vocalsUrl}
                musicUrl={playerUrls.musicUrl}
                stems={playerUrls.stems}
                wav={playerUrls.wav}
                onDownload={handlePlayerDownload}
              />
              <div className="mt-4 flex flex-wrap gap-3 justify-center">
                <button
                  type="button"
                  onClick={() => {
                    setResult(null);
                    setLibEntry(null);
                    setPhase('idle');
                    onReset();
                  }}
                  className="rounded-2xl px-5 py-3 font-black bg-white/5 border border-white/15 hover:bg-white/10"
                >
                  <span className="inline-flex items-center gap-2"><MusicNoteIcon size={19} /> افصل أغنية تانية</span>
                </button>
                {phase === 'done' && result && !result.saved && (
                  <span className="text-sm font-bold text-white/50 self-center">
                    بنحفظ النتيجة في مكتبتك…
                  </span>
                )}
                {phase === 'done' && result?.saved && (
                  <span className="inline-flex items-center gap-1.5 text-sm font-bold text-gold-400 self-center">
                    <CheckIcon size={16} /> اتحفظت في مكتبتك تحت
                  </span>
                )}
              </div>
            </div>
          ) : (
            <UploadBox
              file={file}
              fileInfo={fileInfo}
              onPick={onPick}
              onStart={onStart}
              onReset={onReset}
              busy={busy}
              stems={stems}
              setStems={setStems}
              isPro={isPro}
            />
          )}

          {error && phase !== 'upload' && phase !== 'work' && (
            <div
              role="alert"
              className="mt-4 rounded-2xl border border-red-400/40 bg-red-500/12 px-4 py-3.5 font-bold text-red-200 text-center"
            >
              <span className="inline-flex items-center justify-center gap-2 flex-wrap"><AlertIcon size={18} className="shrink-0" />{error}</span>
            </div>
          )}

          {/* Rights note */}
          <p className="mt-4 text-center text-sm text-white/50 font-semibold leading-relaxed">
            <span className="inline-flex items-center justify-center gap-1.5 flex-wrap"><InfoIcon size={16} className="shrink-0 text-sea-300" /> استخدم صَفا بس مع الأغاني اللي عندك حقوق استخدامها.</span>
            الملفات بتتمسح من السيرفر تلقائياً بعد ساعة.
          </p>
        </section>

        {/* How it works */}
        <div className="mt-14">
          <HowItWorks />
        </div>

        {/* Library */}
        <div className="mt-16">
          <Library refreshKey={libTick} onPlay={playFromLibrary} />
        </div>

        {/* Pricing */}
        <div className="mt-16">
          <Pricing limits={limits} isPro={isPro} />
        </div>

        {/* FAQ */}
        <div className="mt-16">
          <Faq />
        </div>
      </main>

      <Footer />
    </div>
  );
}

// --- helpers -------------------------------------------------------------------
function absolute(url) {
  if (!url) return url;
  if (/^https?:\/\//.test(url)) return url;
  const base = (import.meta.env.VITE_API_URL || '').replace(/\/$/, '');
  return `${base}${url.startsWith('/') ? url : `/${url}`}`;
}

function looksAudio(f) {
  if (!f) return false;
  if (f.type && f.type.startsWith('audio/')) return true;
  const ext = f.name.split('.').pop()?.toLowerCase();
  return ['mp3', 'wav', 'ogg', 'flac', 'm4a', 'aac', 'opus', 'mp4', 'webm'].includes(ext);
}
