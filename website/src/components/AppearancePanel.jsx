import React, { useEffect, useRef, useState } from 'react';
import { THEMES, fileToWallpaperDataUrl } from '../theme';
import { CheckIcon, ImageIcon, PaletteIcon, TrashIcon } from './Icons';

/**
 * Appearance settings (BRAND.md v2): the six themes, a custom photo
 * background picked from the device, and sliders for photo dim + blur
 * and card/bar transparency. Same controls as the Android app's
 * «المظهر والخلفية» sheet. State lives in App and persists locally.
 *
 * Props: appearance, onChange(patch)
 */
export default function AppearancePanel({ appearance, onChange }) {
  const [open, setOpen] = useState(false);
  const fileRef = useRef(null);
  const wrapRef = useRef(null);

  useEffect(() => {
    if (!open) return undefined;
    const onDoc = (e) => {
      if (wrapRef.current && !wrapRef.current.contains(e.target)) setOpen(false);
    };
    document.addEventListener('pointerdown', onDoc);
    return () => document.removeEventListener('pointerdown', onDoc);
  }, [open]);

  const onPickImage = async (e) => {
    const f = e.target.files?.[0];
    e.target.value = '';
    if (!f) return;
    try {
      const dataUrl = await fileToWallpaperDataUrl(f);
      onChange({ wallpaper: dataUrl });
    } catch {
      /* unreadable image — keep the current background */
    }
  };

  return (
    <div ref={wrapRef} className="relative">
      <button
        type="button"
        onClick={() => setOpen((o) => !o)}
        aria-haspopup="dialog"
        aria-expanded={open}
        title="المظهر والخلفية"
        className="inline-flex items-center gap-2 rounded-xl px-3 py-2.5 font-bold text-sm bg-white/5 border border-white/15 hover:bg-white/10"
      >
        <PaletteIcon size={19} />
        <span className="hidden sm:inline">المظهر</span>
      </button>

      {open && (
        <div
          role="dialog"
          aria-label="المظهر والخلفية"
          className="card absolute left-0 top-[calc(100%+10px)] z-50 w-[320px] max-w-[calc(100vw-2rem)] rounded-3xl p-5 text-start"
        >
          <h3 className="font-black text-lg">المظهر والخلفية</h3>
          <p className="mt-1 text-sm text-white/55 font-semibold leading-relaxed">
            اختر ثيماً، أو حطّ صورتك خلفية للموقع كله — وخفّف شفافية البطاقات عشان الصورة تبان من وراها.
          </p>

          {/* Themes */}
          <p className="mt-4 mb-2 text-sm font-black text-white/80">الثيم</p>
          <div className="grid grid-cols-3 gap-2">
            {THEMES.map((t) => {
              const active = appearance.themeId === t.id;
              return (
                <button
                  key={t.id}
                  type="button"
                  onClick={() => onChange({ themeId: t.id })}
                  className={`rounded-2xl border p-2 text-center transition ${
                    active
                      ? 'border-gold-500 bg-white/10'
                      : 'border-white/12 bg-white/5 hover:bg-white/10'
                  }`}
                >
                  <span
                    className="mx-auto mb-1.5 block h-8 w-8 rounded-full border border-white/25"
                    style={{
                      background: `linear-gradient(135deg, ${t.swatch[0]} 50%, ${t.swatch[1]} 50%)`,
                    }}
                  />
                  <span className="block text-xs font-bold text-white/85">{t.name}</span>
                  {active && <CheckIcon size={14} className="mx-auto mt-1 text-gold-400" />}
                </button>
              );
            })}
          </div>

          {/* Custom photo background */}
          <p className="mt-5 mb-2 text-sm font-black text-white/80">صورة من جهازك</p>
          <input
            ref={fileRef}
            type="file"
            accept="image/*"
            className="hidden"
            onChange={onPickImage}
          />
          <div className="flex gap-2">
            <button
              type="button"
              onClick={() => fileRef.current?.click()}
              className="btn-gold flex-1 rounded-2xl px-4 py-3 font-black text-sm inline-flex items-center justify-center gap-2"
            >
              <ImageIcon size={18} />
              اختر صورة للخلفية
            </button>
            {appearance.wallpaper && (
              <button
                type="button"
                onClick={() => onChange({ wallpaper: null })}
                title="إزالة الصورة"
                className="rounded-2xl px-3 py-3 bg-white/5 border border-white/15 text-white/75 hover:bg-white/10"
              >
                <TrashIcon size={18} />
              </button>
            )}
          </div>
          <p className="mt-2 text-xs text-white/45 font-semibold">
            الصورة بتتحفظ على جهازك بس، ومش بتترفع لأي سيرفر.
          </p>

          {/* Sliders */}
          <SliderRow
            label="تعتيم الخلفية"
            valueText={`${Math.round(appearance.wallpaperDim * 100)}٪`}
            value={appearance.wallpaperDim}
            min={0}
            max={0.92}
            step={0.01}
            onChange={(v) => onChange({ wallpaperDim: v })}
          />
          <SliderRow
            label="تمويه الخلفية"
            valueText={`${Math.round(appearance.wallpaperBlur)}px`}
            value={appearance.wallpaperBlur}
            min={0}
            max={24}
            step={1}
            onChange={(v) => onChange({ wallpaperBlur: v })}
          />
          <SliderRow
            label="شفافية البطاقات والأشرطة"
            valueText={`${Math.round(appearance.surfaceAlpha * 100)}٪`}
            value={appearance.surfaceAlpha}
            min={0.45}
            max={1}
            step={0.01}
            onChange={(v) => onChange({ surfaceAlpha: v })}
          />
        </div>
      )}
    </div>
  );
}

function SliderRow({ label, valueText, value, min, max, step, onChange }) {
  const fill = ((value - min) / (max - min)) * 100;
  return (
    <div className="mt-4">
      <div className="mb-1.5 flex items-center justify-between">
        <label className="text-sm font-bold text-white/80">{label}</label>
        <span className="text-sm font-black text-gold-400" dir="ltr">{valueText}</span>
      </div>
      <input
        type="range"
        className="safa-range w-full"
        style={{ '--fill': `${fill}%` }}
        min={min}
        max={max}
        step={step}
        value={value}
        onChange={(e) => onChange(Number(e.target.value))}
        aria-label={label}
      />
    </div>
  );
}
