import React, { useRef, useState } from 'react';
import { fmtSize, fmtTime } from '../api';
import { HeadphonesIcon, MusicNoteIcon, StarIcon, WaveformIcon } from './Icons';

const ACCEPT =
  'audio/mpeg,audio/mp3,audio/x-mp3,audio/wav,audio/x-wav,audio/ogg,audio/flac,audio/aac,audio/mp4,audio/m4a,audio/opus,.mp3,.wav,.ogg,.flac,.m4a,.aac,.opus';

/**
 * Upload area: drag & drop + file picker.
 * Shows picked-file info: name, duration, size, cover art.
 *
 * Props:
 *  file, fileInfo {duration, coverUrl}, onPick(file), onStart(), onReset(),
 *  busy, stems, setStems, isPro
 */
export default function UploadBox({
  file,
  fileInfo,
  onPick,
  onStart,
  onReset,
  busy,
  stems,
  setStems,
  isPro,
}) {
  const inputRef = useRef(null);
  const [drag, setDrag] = useState(false);

  const handleDrop = (e) => {
    e.preventDefault();
    setDrag(false);
    const f = e.dataTransfer?.files?.[0];
    if (f) onPick(f);
  };

  return (
    <div
      className={`card rounded-3xl p-5 sm:p-7 transition-all ${
        drag ? 'drop-active' : ''
      }`}
      onDragOver={(e) => {
        e.preventDefault();
        setDrag(true);
      }}
      onDragLeave={() => setDrag(false)}
      onDrop={handleDrop}
    >
      <input
        ref={inputRef}
        type="file"
        accept={ACCEPT}
        className="hidden"
        onChange={(e) => {
          const f = e.target.files?.[0];
          if (f) onPick(f);
          e.target.value = '';
        }}
      />

      {!file ? (
        <div className="text-center py-4">
          {/* Big upload button */}
          <button
            type="button"
            onClick={() => inputRef.current?.click()}
            className="btn-gold rounded-2xl px-8 py-4 text-xl sm:text-2xl font-black w-full sm:w-auto"
          >
            <span className="inline-flex items-center justify-center gap-2.5"><MusicNoteIcon size={24} /> اختار أغنية من تليفونك</span>
          </button>
          <p className="mt-4 text-sea-300/90 font-semibold">
            أو اسحب أي ملف صوت وسيبه هنا
          </p>
          <p className="mt-1 text-sm text-white/50">
            MP3 · WAV · M4A · OGG · FLAC — لحد ٥٠ ميجا · لحد ١٠ دقايق
          </p>
          <div className="mt-5 flex items-end justify-center gap-1.5 h-12" aria-hidden="true">
            {[10, 22, 34, 18, 40, 26, 14, 30, 20, 38, 24, 12, 32, 16, 28].map((h, i) => (
              <span
                key={i}
                className="wave-bar"
                style={{
                  width: 5,
                  height: h,
                  animation: `wave ${0.9 + (i % 5) * 0.15}s ease-in-out ${i * 0.07}s infinite`,
                }}
              />
            ))}
          </div>
        </div>
      ) : (
        <div>
          <div className="flex items-center gap-4">
            {fileInfo?.coverUrl ? (
              <img
                src={fileInfo.coverUrl}
                alt="غلاف الأغنية"
                className="w-16 h-16 rounded-2xl object-cover border border-gold-500/40 shadow-card"
              />
            ) : (
              <div className="w-16 h-16 rounded-2xl bg-abyss-700 border border-gold-500/30 flex items-center justify-center text-gold-400 shadow-card">
                <HeadphonesIcon size={30} />
              </div>
            )}
            <div className="min-w-0 flex-1">
              <p className="font-bold text-lg truncate" title={file.name}>
                {stripExt(file.name)}
              </p>
              <p className="text-sm text-white/60">
                {fileInfo?.duration ? fmtTime(fileInfo.duration) : '…'} · {fmtSize(file.size)}
              </p>
            </div>
            <button
              type="button"
              onClick={onReset}
              disabled={busy}
              className="shrink-0 rounded-xl px-3 py-2 text-sm font-bold bg-white/5 border border-white/10 hover:bg-white/10 disabled:opacity-40"
            >
              تغيير
            </button>
          </div>

          {/* Advanced options */}
          <div className="mt-5 grid sm:grid-cols-2 gap-3">
            <div className="rounded-2xl bg-abyss-900/70 border border-white/10 p-3">
              <p className="font-bold mb-2 text-sm">طريقة الفصل</p>
              <div className="flex gap-2">
                <button
                  type="button"
                  disabled={busy}
                  onClick={() => setStems(2)}
                  className={`flex-1 rounded-xl px-3 py-2 font-bold text-sm ${
                    stems === 2
                      ? 'bg-gold-500 text-abyss-950'
                      : 'bg-white/5 border border-white/10 hover:bg-white/10'
                  }`}
                >
                  صوت + موسيقى
                </button>
                <button
                  type="button"
                  disabled={busy || !isPro}
                  onClick={() => setStems(4)}
                  title={isPro ? '٤ مسارات منفصلة' : 'ميزة برو'}
                  className={`flex-1 rounded-xl px-3 py-2 font-bold text-sm ${
                    stems === 4
                      ? 'bg-gold-500 text-abyss-950'
                      : 'bg-white/5 border border-white/10 hover:bg-white/10'
                  } ${!isPro ? 'opacity-50 cursor-not-allowed' : ''}`}
                >
                  <span className="inline-flex items-center gap-1.5 justify-center">٤ مسارات {!isPro && <><StarIcon size={14} /> برو</>}</span>
                </button>
              </div>
              <p className="mt-2 text-xs text-white/50">
                {stems === 4
                  ? 'هتاخد: صوت · طبول · بيز · بقية الموسيقى — كل واحد لوحده.'
                  : 'هتاخد ملفين: الصوت بس، والموسيقى بس.'}
              </p>
            </div>
            <div className="rounded-2xl bg-abyss-900/70 border border-white/10 p-3">
              <p className="font-bold mb-2 text-sm">الجودة</p>
              <p className="text-sm text-white/70 leading-relaxed">
                التصدير بصيغة <b className="text-gold-400">MP3 · 320kbps</b> دايماً.
                {isPro ? (
                  ' وبرو يقدر ينزّل WAV كمان من صفحة النتيجة.'
                ) : (
                  ' صيغة WAV متاحة في خطة برو.'
                )}
              </p>
            </div>
          </div>

          <button
            type="button"
            onClick={onStart}
            disabled={busy}
            className="btn-gold rounded-2xl px-8 py-4 text-xl sm:text-2xl font-black w-full mt-5 disabled:cursor-not-allowed"
          >
            <span className="inline-flex items-center justify-center gap-2.5"><WaveformIcon size={22} />{stems === 4 ? 'افصل الأغنية (٤ مسارات)' : 'شيل الموسيقى من الأغنية'}</span>
          </button>
          <p className="mt-3 text-center text-xs text-white/45">
            بتفصل الأغنية بالذكاء الاصطناعي على السيرفر — هوريك التقدم خطوة بخطوة، مش هنوعدك بحاجة فورية.
          </p>
        </div>
      )}
    </div>
  );
}

function stripExt(name) {
  const i = name.lastIndexOf('.');
  return i > 0 ? name.slice(0, i) : name;
}
