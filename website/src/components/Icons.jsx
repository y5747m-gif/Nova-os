import React from 'react';

/**
 * Sound ASO | Safa icon set (BRAND.md): hand-drawn 24px stroke icons,
 * 1.8px stroke, round caps — one consistent line weight, no emoji anywhere.
 */
function Svg({ children, size = 22, className = '', filled = false }) {
  return (
    <svg
      width={size}
      height={size}
      viewBox="0 0 24 24"
      fill={filled ? 'currentColor' : 'none'}
      stroke="currentColor"
      strokeWidth={filled ? 0 : 1.8}
      strokeLinecap="round"
      strokeLinejoin="round"
      className={className}
      aria-hidden="true"
      focusable="false"
    >
      {children}
    </svg>
  );
}

export function MusicNoteIcon(props) {
  return (
    <Svg {...props}>
      <path d="M9 18V5l10-2v13" />
      <circle cx="6.5" cy="18" r="2.5" />
      <circle cx="16.5" cy="16" r="2.5" />
    </Svg>
  );
}

export function MicIcon(props) {
  return (
    <Svg {...props}>
      <path d="M12 2.5a3 3 0 0 1 3 3v5a3 3 0 0 1-6 0v-5a3 3 0 0 1 3-3Z" />
      <path d="M19 10v1a7 7 0 0 1-14 0v-1" />
      <path d="M12 18v3.5" />
    </Svg>
  );
}

/** Five-bar waveform — the brand glyph (same shapes as the logo mark). */
export function WaveformIcon(props) {
  return (
    <Svg {...props} filled>
      <rect x="2.8" y="9.5" width="2.4" height="5" rx="1.2" stroke="none" />
      <rect x="6.8" y="6" width="2.4" height="12" rx="1.2" stroke="none" />
      <rect x="10.8" y="2.5" width="2.4" height="19" rx="1.2" stroke="none" />
      <rect x="14.8" y="6" width="2.4" height="12" rx="1.2" stroke="none" />
      <rect x="18.8" y="9.5" width="2.4" height="5" rx="1.2" stroke="none" />
    </Svg>
  );
}

export function HeadphonesIcon(props) {
  return (
    <Svg {...props}>
      <path d="M4 15v-2a8 8 0 0 1 16 0v2" />
      <rect x="3" y="14" width="4" height="7" rx="1.6" />
      <rect x="17" y="14" width="4" height="7" rx="1.6" />
    </Svg>
  );
}

export function PlayIcon(props) {
  return (
    <Svg {...props} filled>
      <path d="M8 5.2v13.6c0 .9 1 1.5 1.8 1L20 13a1.15 1.15 0 0 0 0-2L9.8 4.2C9 3.7 8 4.3 8 5.2Z" stroke="none" />
    </Svg>
  );
}

export function PauseIcon(props) {
  return (
    <Svg {...props} filled>
      <rect x="6.5" y="5" width="3.6" height="14" rx="1.2" stroke="none" />
      <rect x="13.9" y="5" width="3.6" height="14" rx="1.2" stroke="none" />
    </Svg>
  );
}

export function RewindIcon(props) {
  return (
    <Svg {...props}>
      <path d="M3.5 12a8.5 8.5 0 1 0 2.6-5.9" />
      <path d="M3.5 4v4h4" />
      <path d="M12 8.5v4.2l3 1.8" />
    </Svg>
  );
}

export function FastForwardIcon(props) {
  return (
    <Svg {...props}>
      <path d="M20.5 12a8.5 8.5 0 1 1-2.6-5.9" />
      <path d="M20.5 4v4h-4" />
      <path d="M12 8.5v4.2l-3 1.8" />
    </Svg>
  );
}

export function DownloadIcon(props) {
  return (
    <Svg {...props}>
      <path d="M12 3v11.5" />
      <path d="m7 10.5 5 5 5-5" />
      <path d="M4 19.5h16" />
    </Svg>
  );
}

export function UploadIcon(props) {
  return (
    <Svg {...props}>
      <path d="M12 14.5V3" />
      <path d="m7 7.5 5-5 5 5" />
      <path d="M4 19.5h16" />
    </Svg>
  );
}

export function ImageIcon(props) {
  return (
    <Svg {...props}>
      <rect x="3" y="4" width="18" height="16" rx="2.5" />
      <circle cx="8.8" cy="9.2" r="1.6" />
      <path d="m4.5 18 5-5 3.5 3.5L17 12.5l2.5 2.5" />
    </Svg>
  );
}

export function PaletteIcon(props) {
  return (
    <Svg {...props}>
      <path d="M12 3.5a8.5 8.5 0 1 0 0 17c1.2 0 2-.9 2-2 0-.6-.2-1-.6-1.4-.3-.4-.5-.8-.5-1.3 0-1 .8-1.8 1.9-1.8H17a4.5 4.5 0 0 0 4.5-4.5C21.5 6 17.3 3.5 12 3.5Z" />
      <circle cx="7.6" cy="10.4" r="1.05" fill="currentColor" stroke="none" />
      <circle cx="11" cy="7.4" r="1.05" fill="currentColor" stroke="none" />
      <circle cx="14.8" cy="8.2" r="1.05" fill="currentColor" stroke="none" />
    </Svg>
  );
}

export function TrashIcon(props) {
  return (
    <Svg {...props}>
      <path d="M4 7h16" />
      <path d="M9.5 7V4.8A.8.8 0 0 1 10.3 4h3.4a.8.8 0 0 1 .8.8V7" />
      <path d="M6.5 7l1 13h9l1-13" />
      <path d="M10 11v5M14 11v5" />
    </Svg>
  );
}

export function CheckIcon(props) {
  return (
    <Svg {...props}>
      <path d="m4.5 12.5 5 5L19.5 7" />
    </Svg>
  );
}

export function AlertIcon(props) {
  return (
    <Svg {...props}>
      <path d="M12 4 2.8 20h18.4L12 4Z" />
      <path d="M12 10v4.2" />
      <circle cx="12" cy="17.2" r="0.6" fill="currentColor" stroke="none" />
    </Svg>
  );
}

export function InfoIcon(props) {
  return (
    <Svg {...props}>
      <circle cx="12" cy="12" r="9" />
      <path d="M12 11v5" />
      <circle cx="12" cy="8" r="0.7" fill="currentColor" stroke="none" />
    </Svg>
  );
}

export function StarIcon(props) {
  return (
    <Svg {...props}>
      <path d="m12 3.6 2.6 5.3 5.8.8-4.2 4.1 1 5.8-5.2-2.8-5.2 2.8 1-5.8L3.6 9.7l5.8-.8L12 3.6Z" />
    </Svg>
  );
}

export function SearchIcon(props) {
  return (
    <Svg {...props}>
      <circle cx="10.8" cy="10.8" r="6.3" />
      <path d="m15.6 15.6 5 5" />
    </Svg>
  );
}

export function LibraryIcon(props) {
  return (
    <Svg {...props}>
      <path d="M4 4v16" />
      <path d="M8.5 4.8v14.4" />
      <path d="M13 5.5v11l7.5-2.2v-11L13 5.5Z" />
    </Svg>
  );
}

export function SmartphoneIcon(props) {
  return (
    <Svg {...props}>
      <rect x="7" y="2.8" width="10" height="18.4" rx="2.2" />
      <path d="M10.8 18.2h2.4" />
    </Svg>
  );
}

export function BotIcon(props) {
  return (
    <Svg {...props}>
      <rect x="4" y="8" width="16" height="11" rx="2.5" />
      <path d="M12 8V4.5" />
      <circle cx="12" cy="3.6" r="1.1" />
      <circle cx="9" cy="13.2" r="0.7" fill="currentColor" stroke="none" />
      <circle cx="15" cy="13.2" r="0.7" fill="currentColor" stroke="none" />
      <path d="M9.5 16.4h5" />
    </Svg>
  );
}

export function XIcon(props) {
  return (
    <Svg {...props}>
      <path d="m6 6 12 12M18 6 6 18" />
    </Svg>
  );
}

export function ChevronDownIcon(props) {
  return (
    <Svg {...props}>
      <path d="m6 9.5 6 6 6-6" />
    </Svg>
  );
}
