import React from 'react';

/** Safa logo: gold 4-point star with sound waves that split into two streams. */
export default function Logo({ size = 40, withText = true }) {
  return (
    <span className="inline-flex items-center gap-2.5 select-none">
      <svg
        width={size}
        height={size}
        viewBox="0 0 64 64"
        fill="none"
        aria-hidden="true"
        className="drop-shadow-[0_0_10px_rgba(245,195,60,0.55)]"
      >
        <defs>
          <linearGradient id="safaStar" x1="0" y1="0" x2="64" y2="64">
            <stop offset="0%" stopColor="#ffe9a8" />
            <stop offset="55%" stopColor="#f5c33c" />
            <stop offset="100%" stopColor="#d9a521" />
          </linearGradient>
          <linearGradient id="safaWaveA" x1="0" y1="0" x2="0" y2="1">
            <stop offset="0%" stopColor="#7fd4ff" />
            <stop offset="100%" stopColor="#1899d6" />
          </linearGradient>
        </defs>

        {/* 4-point star */}
        <path
          d="M32 4 L37.5 26.5 L60 32 L37.5 37.5 L32 60 L26.5 37.5 L4 32 L26.5 26.5 Z"
          fill="url(#safaStar)"
        />
        {/* center sparkle */}
        <circle cx="32" cy="32" r="3.2" fill="#fff7dd" />

        {/* wave splitting into two streams (below the star) */}
        <path
          d="M14 52 q4 -6 8 0 q4 6 8 0 q4 -6 8 0 q4 6 8 0"
          stroke="#7fd4ff"
          strokeWidth="3"
          strokeLinecap="round"
          fill="none"
          opacity="0.9"
        />
        <path
          d="M14 58 q4 -5 8 0 q4 5 8 0 q4 -5 8 0 q4 5 8 0"
          stroke="url(#safaWaveA)"
          strokeWidth="2.4"
          strokeLinecap="round"
          fill="none"
          opacity="0.55"
        />
      </svg>
      {withText && (
        <span className="leading-none">
          <span className="block text-xl font-black tracking-tight text-gold-gradient" dir="ltr">
            Sound ASO
          </span>
          <span className="block text-[11px] font-semibold text-sea-300/90">
            مشغل موسيقى • صَفا
          </span>
        </span>
      )}
    </span>
  );
}
