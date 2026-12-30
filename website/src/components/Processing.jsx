import React from 'react';
import { CheckIcon } from './Icons';

/**
 * Processing screen: animated waveform + REAL progress + 3 steps.
 *
 * Props:
 *  phase: 'upload' | 'work' | 'done'
 *  uploadPct: 0..100 (real, from XHR)
 *  status: server status object {progress, stageLabel, queuePosition, status}
 *  title: song title
 *  onCancel()
 */
export default function Processing({ phase, uploadPct, status, title, onCancel }) {
  const serverPct = status?.progress ?? 0;
  const stageLabel = status?.stageLabel || 'بنجهّز…';

  // Overall bar: upload occupies the first slice, server work the rest.
  const overall =
    phase === 'upload' ? Math.round(uploadPct * 0.25) : 25 + Math.round(serverPct * 0.75);

  const steps = [
    {
      key: 'upload',
      label: 'بنرفع الأغنية',
      state: phase === 'upload' ? 'active' : 'done',
      detail: phase === 'upload' ? `${uploadPct}٪` : 'خلصنا الرفع',
    },
    {
      key: 'separate',
      label: 'بنفصل الصوت عن الموسيقى',
      state:
        phase !== 'upload' && serverPct < 100 ? 'active' : phase !== 'upload' ? 'done' : 'pending',
      detail:
        phase !== 'upload'
          ? status?.queuePosition > 0
            ? `في الانتظار: رقم ${status.queuePosition}`
            : `${serverPct}٪`
          : 'لسه',
    },
    {
      key: 'prepare',
      label: 'بنجهّز النتيجة',
      state: serverPct >= 100 ? 'done' : 'pending',
      detail: serverPct >= 100 ? 'جاهزة' : 'لسه',
    },
  ];

  return (
    <div className="card rounded-3xl p-5 sm:p-7">
      <p className="text-center text-sm text-sea-300 font-bold mb-1">بنشتغل على…</p>
      <h3 className="text-center text-xl sm:text-2xl font-black truncate">{title}</h3>

      {/* Animated waveform */}
      <div className="mt-6 flex items-center justify-center gap-1.5 h-20" aria-hidden="true">
        {Array.from({ length: 28 }).map((_, i) => {
          const h = 14 + Math.round(38 * Math.abs(Math.sin(i * 0.7)));
          const on = (i / 28) * 100 <= overall;
          return (
            <span
              key={i}
              className={`wave-bar ${on ? 'gold' : ''}`}
              style={{
                width: 6,
                height: h,
                animation: `wave ${0.8 + (i % 4) * 0.18}s ease-in-out ${i * 0.05}s infinite`,
                opacity: on ? 1 : 0.45,
              }}
            />
          );
        })}
      </div>

      {/* Real progress bar */}
      <div className="mt-4 h-4 rounded-full bg-white/10 overflow-hidden border border-white/10">
        <div
          className="h-full rounded-full transition-all duration-500"
          style={{
            width: `${Math.max(overall, 3)}%`,
            background:
              'linear-gradient(90deg, rgb(var(--accent2-rgb)), rgb(var(--accent-rgb)))',
          }}
        >
          <div className="h-full w-full progress-shimmer animate-shimmer" />
        </div>
      </div>
      <div className="mt-2 flex items-center justify-between text-sm font-bold">
        <span className="text-white/70">
          {phase === 'upload' ? 'بنرفع الأغنية…' : stageLabel}
        </span>
        <span className="text-gold-400">{overall}٪</span>
      </div>

      {/* Steps */}
      <ol className="mt-5 space-y-2.5">
        {steps.map((s) => (
          <li
            key={s.key}
            className={`flex items-center gap-3 rounded-2xl px-4 py-3 border ${
              s.state === 'active'
                ? 'border-gold-500/60 bg-gold-500/10'
                : s.state === 'done'
                  ? 'border-white/10 bg-white/5'
                  : 'border-white/5 bg-transparent opacity-60'
            }`}
          >
            <span
              className={`w-8 h-8 shrink-0 rounded-full flex items-center justify-center font-black ${
                s.state === 'done'
                  ? 'bg-gold-500 text-abyss-950'
                  : s.state === 'active'
                    ? 'bg-gold-500/20 text-gold-400 border-2 border-gold-500 animate-pulse'
                    : 'bg-white/5 text-white/50 border border-white/10'
              }`}
            >
              {s.state === 'done' ? <CheckIcon size={16} /> : steps.indexOf(s) + 1}
            </span>
            <span className="flex-1 font-bold">{s.label}</span>
            <span className="text-sm text-white/60 font-semibold">{s.detail}</span>
          </li>
        ))}
      </ol>

      <p className="mt-4 text-center text-sm text-white/55">
        الفصل الحقيقي بالذكاء الاصطناعي بياخد وقت على حسب طول الأغنية وضغط السيرفر —
        هنوريك التقدم الحقيقي أول بأول.
      </p>

      <button
        type="button"
        onClick={onCancel}
        className="mt-3 w-full rounded-xl px-4 py-2.5 font-bold bg-white/5 border border-white/10 hover:bg-white/10"
      >
        إلغاء
      </button>
    </div>
  );
}
