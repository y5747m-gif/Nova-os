import React, { useEffect, useMemo, useRef, useState } from 'react';
import { fmtTime } from '../api';

const MODES = [
  { key: 'original', label: 'الأصلية', icon: '🎧' },
  { key: 'vocals', label: 'الصوت بس', icon: '🎤' },
  { key: 'music', label: 'الموسيقى بس', icon: '🎸' },
];

const SPEEDS = [0.5, 0.75, 1, 1.25, 1.5, 2];

/**
 * Result player — THE core feature.
 * Three <audio> elements (original / vocals / music) kept in sync.
 * Switching mode is INSTANT and keeps the same playback position.
 *
 * Props:
 *  title, engine,
 *  originalUrl, vocalsUrl, musicUrl,
 *  stems: { drums?, bass?, other? } urls
 *  wav: { vocals?, music? } urls (Pro)
 *  onDownload(kind, url, filename)
 */
export default function Player({
  title,
  engine,
  originalUrl,
  vocalsUrl,
  musicUrl,
  stems = {},
  wav = {},
  onDownload,
}) {
  const audioRefs = {
    original: useRef(null),
    vocals: useRef(null),
    music: useRef(null),
  };

  const [mode, setMode] = useState('original');
  const [playing, setPlaying] = useState(false);
  const [time, setTime] = useState(0);
  const [duration, setDuration] = useState(0);
  const [speedIdx, setSpeedIdx] = useState(2); // 1x
  const speed = SPEEDS[speedIdx];

  // خلفية المشغّل من صورة المستخدم (تُحفظ في جلسة المتصفح الحالية)
  const [bg, setBg] = useState(null);
  const bgInputRef = useRef(null);
  const onBgPick = (e) => {
    const f = e.target.files?.[0];
    if (f) {
      if (bg) URL.revokeObjectURL(bg);
      setBg(URL.createObjectURL(f));
    }
    e.target.value = '';
  };

  const activeRef = () => audioRefs[mode].current;
  const allRefs = () => [
    audioRefs.original.current,
    audioRefs.vocals.current,
    audioRefs.music.current,
  ].filter(Boolean);

  // Keep all tracks at the same speed.
  useEffect(() => {
    allRefs().forEach((a) => {
      a.playbackRate = speed;
    });
  }, [speed]);

  const onMeta = (e) => {
    if (Number.isFinite(e.currentTarget.duration)) {
      setDuration(e.currentTarget.duration);
    }
  };

  const onTime = (e) => {
    // Only the active element drives the UI clock.
    if (e.currentTarget === activeRef()) setTime(e.currentTarget.currentTime);
  };

  const onEnded = () => {
    setPlaying(false);
    allRefs().forEach((a) => a.pause());
  };

  const switchMode = (next) => {
    if (next === mode) return;
    const cur = activeRef();
    const wasPlaying = cur && !cur.paused;
    const t = cur ? cur.currentTime : time;
    const rate = cur ? cur.playbackRate : speed;

    allRefs().forEach((a) => a.pause());

    const target = audioRefs[next].current;
    if (target) {
      target.currentTime = t;
      target.playbackRate = rate;
      if (wasPlaying) target.play().catch(() => {});
    }
    setTime(t);
    setMode(next);
  };

  const togglePlay = () => {
    const a = activeRef();
    if (!a) return;
    if (a.paused) {
      a.play().catch(() => {});
      setPlaying(true);
    } else {
      a.pause();
      setPlaying(false);
    }
  };

  const seekTo = (ratio) => {
    if (!duration) return;
    const t = Math.min(Math.max(ratio, 0), 1) * duration;
    allRefs().forEach((a) => {
      try {
        a.currentTime = t;
      } catch {
        /* metadata still loading */
      }
    });
    setTime(t);
  };

  const skipBy = (delta) => {
    const a = activeRef();
    if (!a) return;
    const t = Math.min(Math.max(a.currentTime + delta, 0), duration || a.duration || 0);
    allRefs().forEach((el) => {
      try {
        el.currentTime = t;
      } catch {
        /* ignore */
      }
    });
    setTime(t);
  };

  const progress = duration ? (time / duration) * 100 : 0;

  // Decorative-but-seekable waveform (deterministic heights).
  const bars = useMemo(() => {
    const seed = (title || 'safa').length * 7 + 13;
    return Array.from({ length: 84 }, (_, i) => {
      const v = Math.sin(i * 0.9 + seed) * 0.5 + Math.sin(i * 0.23 + seed * 2) * 0.5;
      return 18 + Math.round(Math.abs(v) * 62);
    });
  }, [title]);

  const waveRef = useRef(null);
  const onWaveClick = (e) => {
    const el = waveRef.current;
    if (!el) return;
    const rect = el.getBoundingClientRect();
    // RTL: the bar starts from the right.
    const ratio = 1 - (e.clientX - rect.left) / rect.width;
    seekTo(ratio);
  };

  const dl = (kind, url, filename) => {
    if (onDownload) onDownload(kind, url, filename);
    else {
      const a = document.createElement('a');
      a.href = url;
      a.download = filename;
      document.body.appendChild(a);
      a.click();
      a.remove();
    }
  };

  const base = (title || 'أغنية').replace(/[\\/:*?"<>|]/g, '-').slice(0, 60) || 'أغنية';
  const hasStems = stems && (stems.drums || stems.bass || stems.other);

  return (
    <div
      className="card rounded-3xl p-5 sm:p-7 relative overflow-hidden"
      style={
        bg
          ? { backgroundImage: `url(${bg})`, backgroundSize: 'cover', backgroundPosition: 'center' }
          : undefined
      }
    >
      {bg && (
        <div className="absolute inset-0" style={{ background: 'rgba(4,9,20,0.82)' }} aria-hidden="true" />
      )}
      <div className="relative">
      <input
        ref={bgInputRef}
        type="file"
        accept="image/*"
        className="hidden"
        onChange={onBgPick}
      />
      {/* Hidden synced audio elements */}
      <audio
        ref={audioRefs.original}
        src={originalUrl || undefined}
        preload="metadata"
        onLoadedMetadata={onMeta}
        onTimeUpdate={onTime}
        onEnded={onEnded}
        onPlay={() => setPlaying(true)}
        onPause={() => setPlaying(false)}
      />
      <audio
        ref={audioRefs.vocals}
        src={vocalsUrl || undefined}
        preload="metadata"
        onLoadedMetadata={onMeta}
        onTimeUpdate={onTime}
        onEnded={onEnded}
      />
      <audio
        ref={audioRefs.music}
        src={musicUrl || undefined}
        preload="metadata"
        onLoadedMetadata={onMeta}
        onTimeUpdate={onTime}
        onEnded={onEnded}
      />

      <div className="flex items-start justify-between gap-3">
        <div className="min-w-0">
          <h3 className="text-xl sm:text-2xl font-black truncate">{title}</h3>
          <p className="text-sm text-white/55 font-semibold mt-0.5">
            {engine === 'spleeter'
              ? 'اتعملت بالمحرك الخفيف (Spleeter)'
              : engine
                ? `اتعملت بالذكاء الاصطناعي (${engine})`
                : 'جاهزة للتشغيل'}
          </p>
        </div>
        <span className="shrink-0 rounded-full bg-gold-500/15 border border-gold-500/40 text-gold-400 text-xs font-black px-3 py-1.5">
          جاهزة 🎉
        </span>
      </div>

      {/* خلفية المشغّل من صورة المستخدم */}
      <div className="mt-4 flex flex-wrap gap-2">
        <button
          type="button"
          onClick={() => bgInputRef.current?.click()}
          className="rounded-xl px-4 py-2 text-sm font-black bg-white/5 border border-gold-500/40 text-gold-400 hover:bg-white/10"
        >
          🖼️ خلفية من صوري
        </button>
        {bg && (
          <button
            type="button"
            onClick={() => {
              URL.revokeObjectURL(bg);
              setBg(null);
            }}
            className="rounded-xl px-3 py-2 text-sm font-bold bg-white/5 border border-white/15 text-white/70 hover:bg-white/10"
          >
            إزالة الخلفية
          </button>
        )}
      </div>

      {/* 3-way toggle — instant, same position */}
      <div className="mt-5 grid grid-cols-3 gap-2 p-1.5 rounded-2xl bg-abyss-950/70 border border-white/10">
        {MODES.map((m) => {
          const url =
            m.key === 'original' ? originalUrl : m.key === 'vocals' ? vocalsUrl : musicUrl;
          const disabled = !url;
          const active = mode === m.key;
          return (
            <button
              key={m.key}
              type="button"
              disabled={disabled}
              onClick={() => switchMode(m.key)}
              className={`rounded-xl px-2 py-3 font-black text-sm sm:text-base transition-all ${
                active
                  ? 'btn-gold shadow-gold'
                  : 'bg-white/5 hover:bg-white/10 text-white/80'
              } ${disabled ? 'opacity-35 cursor-not-allowed' : ''}`}
            >
              <span className="block text-lg leading-none mb-1">{m.icon}</span>
              {m.label}
            </button>
          );
        })}
      </div>
      <p className="mt-2 text-center text-xs text-white/50 font-semibold">
        بدّل بينهم في أي لحظة — الصوت هيكمل من نفس الثانية بالظبط، عشان تسمع الفرق بنفسك.
      </p>

      {/* Waveform seek bar */}
      <div
        ref={waveRef}
        onClick={onWaveClick}
        className="mt-5 relative h-24 rounded-2xl bg-abyss-950/60 border border-white/10 px-3 flex items-center gap-[3px] cursor-pointer overflow-hidden"
        role="slider"
        aria-label="شريط التقدم"
        aria-valuemin={0}
        aria-valuemax={Math.round(duration)}
        aria-valuenow={Math.round(time)}
      >
        {bars.map((h, i) => {
          const on = ((i + 0.5) / bars.length) * 100 <= progress;
          return (
            <span
              key={i}
              className={`wave-bar flex-1 ${on ? 'gold' : ''}`}
              style={{ height: h, opacity: on ? 1 : 0.4 }}
            />
          );
        })}
        {/* playhead */}
        <span
          className="absolute top-0 bottom-0 w-[3px] bg-gold-300 shadow-[0_0_10px_rgba(245,195,60,0.9)] pointer-events-none"
          style={{ right: `${progress}%` }}
        />
      </div>

      {/* Time + controls */}
      <div className="mt-4 flex items-center justify-between text-sm font-bold text-white/70">
        <span dir="ltr">{fmtTime(time)}</span>
        <span dir="ltr">{fmtTime(duration)}</span>
      </div>

      <div className="mt-3 flex items-center justify-center gap-3 sm:gap-4">
        <button
          type="button"
          onClick={() => skipBy(-10)}
          className="w-12 h-12 rounded-full bg-white/5 border border-white/15 hover:bg-white/10 font-black text-sm"
          aria-label="رجوع ١٠ ثواني"
        >
          ⏪
        </button>
        <button
          type="button"
          onClick={togglePlay}
          className="btn-gold w-16 h-16 rounded-full text-2xl font-black flex items-center justify-center"
          aria-label={playing ? 'إيقاف مؤقت' : 'تشغيل'}
        >
          {playing ? '⏸' : '▶'}
        </button>
        <button
          type="button"
          onClick={() => skipBy(10)}
          className="w-12 h-12 rounded-full bg-white/5 border border-white/15 hover:bg-white/10 font-black text-sm"
          aria-label="تقديم ١٠ ثواني"
        >
          ⏩
        </button>
      </div>

      {/* Speed + volume-ish row */}
      <div className="mt-4 flex items-center justify-between gap-3">
        <div className="flex items-center gap-1.5">
          <span className="text-sm font-bold text-white/60">السرعة</span>
          {SPEEDS.map((s, i) => (
            <button
              key={s}
              type="button"
              onClick={() => setSpeedIdx(i)}
              className={`rounded-lg px-2.5 py-1.5 text-sm font-black ${
                i === speedIdx
                  ? 'bg-gold-500 text-abyss-950'
                  : 'bg-white/5 border border-white/10 hover:bg-white/10'
              }`}
            >
              {s}×
            </button>
          ))}
        </div>
        <span className="text-sm font-bold text-sea-300">
          {MODES.find((m) => m.key === mode)?.label} دلوقتي
        </span>
      </div>

      {/* Downloads */}
      <div className="mt-6 grid sm:grid-cols-2 gap-3">
        <button
          type="button"
          onClick={() => dl('vocals', vocalsUrl, `${base} - الصوت بس.mp3`)}
          className="btn-gold rounded-2xl px-4 py-3.5 font-black"
        >
          🎤 تحميل الصوت بس · MP3
        </button>
        <button
          type="button"
          onClick={() => dl('music', musicUrl, `${base} - الموسيقى بس.mp3`)}
          className="rounded-2xl px-4 py-3.5 font-black bg-sea-500/20 border-2 border-sea-400/60 text-sea-300 hover:bg-sea-500/30 transition"
        >
          🎸 تحميل الموسيقى بس · MP3
        </button>
        {wav?.vocals && (
          <button
            type="button"
            onClick={() => dl('vocals_wav', wav.vocals, `${base} - الصوت بس.wav`)}
            className="rounded-2xl px-4 py-3 font-black bg-white/5 border border-gold-500/40 text-gold-400 hover:bg-white/10"
          >
            🎤 الصوت بس · WAV ⭐
          </button>
        )}
        {wav?.music && (
          <button
            type="button"
            onClick={() => dl('music_wav', wav.music, `${base} - الموسيقى بس.wav`)}
            className="rounded-2xl px-4 py-3 font-black bg-white/5 border border-gold-500/40 text-gold-400 hover:bg-white/10"
          >
            🎸 الموسيقى بس · WAV ⭐
          </button>
        )}
      </div>

      {/* 4-stem downloads */}
      {hasStems && (
        <div className="mt-5 rounded-2xl bg-abyss-950/60 border border-white/10 p-4">
          <p className="font-black mb-1">⭐ المسارات المنفصلة (٤ مسارات)</p>
          <p className="text-sm text-white/55 mb-3">
            كل مسار لوحده — حمّل اللي يعجبك وامزجه براحتك.
          </p>
          <div className="grid grid-cols-2 sm:grid-cols-3 gap-2">
            {stems.drums && (
              <StemButton
                label="🥁 الطبول"
                url={stems.drums}
                onClick={() => dl('stem_drums', stems.drums, `${base} - طبول.mp3`)}
              />
            )}
            {stems.bass && (
              <StemButton
                label="🎛 البيز"
                url={stems.bass}
                onClick={() => dl('stem_bass', stems.bass, `${base} - بيز.mp3`)}
              />
            )}
            {stems.other && (
              <StemButton
                label="🎹 بقية الموسيقى"
                url={stems.other}
                onClick={() => dl('stem_other', stems.other, `${base} - بقية الموسيقى.mp3`)}
              />
            )}
          </div>
        </div>
      )}
      </div>
    </div>
  );
}

function StemButton({ label, onClick }) {
  return (
    <button
      type="button"
      onClick={onClick}
      className="rounded-xl px-3 py-2.5 font-bold text-sm bg-white/5 border border-white/12 hover:bg-white/10 hover:border-gold-500/50 transition"
    >
      {label}
      <span className="block text-[11px] text-white/45 font-semibold mt-0.5">MP3 · 320k</span>
    </button>
  );
}
