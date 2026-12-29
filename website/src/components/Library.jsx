import React, { useCallback, useEffect, useState } from 'react';
import { fmtTime } from '../api';
import {
  listLibrary,
  deleteFromLibrary,
  downloadBlob,
  safeFilename,
} from '../library';

/**
 * My Library — songs saved in the browser (IndexedDB).
 * Re-download without re-processing.
 *
 * Props:
 *  refreshKey: bump to reload after a new save
 *  onPlay(entry): open entry in the player
 */
export default function Library({ refreshKey, onPlay }) {
  const [items, setItems] = useState([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');

  const load = useCallback(async () => {
    setLoading(true);
    try {
      const all = await listLibrary();
      setItems(all);
      setError('');
    } catch {
      setError('مقدرتش أقرأ مكتبتك. المتصفح مش داعم التخزين المحلي هنا.');
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    load();
  }, [load, refreshKey]);

  const remove = async (id) => {
    await deleteFromLibrary(id);
    load();
  };

  if (loading) {
    return (
      <section id="library" className="scroll-mt-24">
        <SectionTitle title="مكتبتي" subtitle="الأغاني اللي فصلتها قبل كده، محفوظة في متصفحك" />
        <p className="text-white/60 font-semibold text-center py-8">بنحمّل مكتبتك…</p>
      </section>
    );
  }

  return (
    <section id="library" className="scroll-mt-24">
      <SectionTitle title="مكتبتي" subtitle="الأغاني اللي فصلتها قبل كده، محفوظة في متصفحك" />

      {error && (
        <p className="text-center text-red-300 font-bold bg-red-500/10 border border-red-400/30 rounded-2xl px-4 py-3">
          {error}
        </p>
      )}

      {items.length === 0 ? (
        <div className="card rounded-3xl p-8 text-center">
          <div className="text-5xl mb-3">📭</div>
          <p className="font-black text-lg">لسه مفيش أغاني في مكتبتك</p>
          <p className="text-white/55 mt-1 font-semibold">
            أوّل أغنية هتفصلها هنا هتلاقيها محفوظة على طول، وتقدر تنزّلها تاني في أي وقت من غير ما تعيد الفصل.
          </p>
        </div>
      ) : (
        <div className="max-h-[480px] overflow-y-auto nice-scroll space-y-3 pe-1">
          {items.map((it) => (
            <div
              key={it.id}
              className="card rounded-2xl p-3.5 flex items-center gap-3"
            >
              <div className="w-12 h-12 shrink-0 rounded-xl bg-gradient-to-br from-abyss-600 to-abyss-800 border border-gold-500/30 flex items-center justify-center text-xl">
                🎵
              </div>
              <div className="min-w-0 flex-1">
                <p className="font-bold truncate" title={it.title}>
                  {it.title}
                </p>
                <p className="text-xs text-white/50 font-semibold">
                  {it.duration ? fmtTime(it.duration) : ''} · {fmtDate(it.createdAt)}
                  {it.engine ? ` · ${it.engine}` : ''}
                </p>
              </div>
              <div className="flex shrink-0 gap-2">
                <button
                  type="button"
                  onClick={() => onPlay?.(it)}
                  className="rounded-xl px-3 py-2 text-sm font-black btn-gold"
                  title="شغّل"
                >
                  ▶ شغّل
                </button>
                {it.vocals && (
                  <button
                    type="button"
                    onClick={() =>
                      downloadBlob(it.vocals, safeFilename(it.title, 'الصوت بس.mp3'))
                    }
                    className="rounded-xl px-3 py-2 text-sm font-bold bg-white/5 border border-white/12 hover:bg-white/10"
                    title="تحميل الصوت بس"
                  >
                    🎤
                  </button>
                )}
                {it.music && (
                  <button
                    type="button"
                    onClick={() =>
                      downloadBlob(it.music, safeFilename(it.title, 'الموسيقى بس.mp3'))
                    }
                    className="rounded-xl px-3 py-2 text-sm font-bold bg-white/5 border border-white/12 hover:bg-white/10"
                    title="تحميل الموسيقى بس"
                  >
                    🎸
                  </button>
                )}
                <button
                  type="button"
                  onClick={() => remove(it.id)}
                  className="rounded-xl px-3 py-2 text-sm font-bold bg-red-500/10 border border-red-400/25 text-red-300 hover:bg-red-500/20"
                  title="احذف من المكتبة"
                >
                  🗑
                </button>
              </div>
            </div>
          ))}
        </div>
      )}
    </section>
  );
}

export function SectionTitle({ title, subtitle, icon }) {
  return (
    <div className="text-center mb-6">
      <h2 className="text-3xl sm:text-4xl font-black">
        {icon ? <span className="me-2">{icon}</span> : null}
        {title}
      </h2>
      {subtitle && (
        <p className="mt-2 text-white/60 font-semibold text-lg">{subtitle}</p>
      )}
    </div>
  );
}

function fmtDate(ts) {
  if (!ts) return '';
  try {
    return new Date(ts).toLocaleDateString('ar-EG', {
      day: 'numeric',
      month: 'short',
    });
  } catch {
    return '';
  }
}
