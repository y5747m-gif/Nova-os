import React from 'react';

/**
 * Sound ASO mark (BRAND.md v2): five waveform bars in a rounded tile,
 * centre bar in the accent colour. No star, no sparkle, no glow.
 * Colours come from the active theme's CSS variables, so the mark
 * recolours itself with midnight/emerald/crimson/... automatically.
 */
export default function Logo({ size = 40, withText = true }) {
  const tile = Math.round(size * 0.92);
  return (
    <span className="inline-flex items-center gap-2.5 select-none">
      <svg
        width={tile}
        height={tile}
        viewBox="0 0 64 64"
        fill="none"
        aria-hidden="true"
        className="shrink-0"
      >
        <rect x="1.5" y="1.5" width="61" height="61" rx="15" fill="rgb(var(--deep-rgb))" />
        <rect x="1.5" y="1.5" width="61" height="61" rx="15" stroke="rgb(var(--accent-rgb) / 0.35)" strokeWidth="1.5" />
        {/* waveform bars: heights 18 / 34 / 52 / 34 / 18, centred at x = 16/24/32/40/48 */}
        <rect x="13" y="23" width="6" height="18" rx="3" fill="rgb(var(--text-rgb, 237 239 241))" opacity="0.85" />
        <rect x="21" y="15" width="6" height="34" rx="3" fill="rgb(var(--text-rgb, 237 239 241))" opacity="0.92" />
        <rect x="29" y="6" width="6" height="52" rx="3" fill="rgb(var(--accent-rgb))" />
        <rect x="37" y="15" width="6" height="34" rx="3" fill="rgb(var(--text-rgb, 237 239 241))" opacity="0.92" />
        <rect x="45" y="23" width="6" height="18" rx="3" fill="rgb(var(--text-rgb, 237 239 241))" opacity="0.85" />
      </svg>
      {withText && (
        <span className="leading-none">
          <span
            className="block text-[17px] font-extrabold tracking-[0.14em] text-white"
            dir="ltr"
          >
            SOUND <span className="text-accentword">ASO</span>
          </span>
          <span className="mt-1 block text-[11px] font-semibold text-white/55">
            مشغل موسيقى • صَفا
          </span>
        </span>
      )}
    </span>
  );
}
