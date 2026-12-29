// Sound ASO | Safa — design tokens shared with the Android app (see BRAND.md).
// Each theme is a set of RGB triplets so Tailwind opacity modifiers keep working:
//   abyss-*  -> background ramp (bg/deep/surface/raised)
//   gold-*   -> accent ramp
//   sea-*    -> secondary accent ramp

export const THEMES = [
  {
    id: 'midnight',
    name: 'ليلية',
    swatch: ['#0B0E13', '#C8A35F'],
    vars: {
      '--bg-rgb': '11 14 19',
      '--deep-rgb': '16 21 27',
      '--surface-rgb': '21 27 34',
      '--raised-rgb': '28 36 46',
      '--accent-rgb': '200 163 95',
      '--accent-soft-rgb': '224 197 145',
      '--accent-deep-rgb': '165 130 68',
      '--accent2-rgb': '143 163 184',
      '--accent2-soft-rgb': '179 194 209',
      '--on-accent': '#1A1405',
    },
  },
  {
    id: 'emerald',
    name: 'زمردية',
    swatch: ['#0A100E', '#4FAE8B'],
    vars: {
      '--bg-rgb': '10 16 14',
      '--deep-rgb': '14 22 19',
      '--surface-rgb': '18 26 23',
      '--raised-rgb': '26 38 32',
      '--accent-rgb': '79 174 139',
      '--accent-soft-rgb': '126 200 168',
      '--accent-deep-rgb': '54 138 108',
      '--accent2-rgb': '156 168 158',
      '--accent2-soft-rgb': '188 199 190',
      '--on-accent': '#061410',
    },
  },
  {
    id: 'crimson',
    name: 'قرمزية',
    swatch: ['#120D0E', '#C96A5E'],
    vars: {
      '--bg-rgb': '18 13 14',
      '--deep-rgb': '24 18 19',
      '--surface-rgb': '27 20 22',
      '--raised-rgb': '38 28 30',
      '--accent-rgb': '201 106 94',
      '--accent-soft-rgb': '222 142 130',
      '--accent-deep-rgb': '165 78 68',
      '--accent2-rgb': '171 157 158',
      '--accent2-soft-rgb': '199 187 189',
      '--on-accent': '#200B08',
    },
  },
  {
    id: 'violet',
    name: 'بنفسجية',
    swatch: ['#0E0D14', '#9B8CD9'],
    vars: {
      '--bg-rgb': '14 13 20',
      '--deep-rgb': '19 18 27',
      '--surface-rgb': '23 21 34',
      '--raised-rgb': '32 29 48',
      '--accent-rgb': '155 140 217',
      '--accent-soft-rgb': '183 168 232',
      '--accent-deep-rgb': '122 106 190',
      '--accent2-rgb': '151 158 184',
      '--accent2-soft-rgb': '184 190 208',
      '--on-accent': '#171126',
    },
  },
  {
    id: 'ocean',
    name: 'محيطية',
    swatch: ['#0A0F14', '#6FA8C9'],
    vars: {
      '--bg-rgb': '10 15 20',
      '--deep-rgb': '13 20 27',
      '--surface-rgb': '18 26 34',
      '--raised-rgb': '25 36 47',
      '--accent-rgb': '111 168 201',
      '--accent-soft-rgb': '148 190 216',
      '--accent-deep-rgb': '82 133 165',
      '--accent2-rgb': '200 163 95',
      '--accent2-soft-rgb': '224 197 145',
      '--on-accent': '#08141E',
    },
  },
  {
    id: 'mono',
    name: 'أحادية',
    swatch: ['#0C0C0D', '#D8D8D8'],
    vars: {
      '--bg-rgb': '12 12 13',
      '--deep-rgb': '17 17 18',
      '--surface-rgb': '21 21 22',
      '--raised-rgb': '29 29 31',
      '--accent-rgb': '216 216 216',
      '--accent-soft-rgb': '238 238 238',
      '--accent-deep-rgb': '178 178 178',
      '--accent2-rgb': '154 154 154',
      '--accent2-soft-rgb': '190 190 190',
      '--on-accent': '#111111',
    },
  },
];

export const DEFAULT_APPEARANCE = {
  themeId: 'midnight',
  // Custom background image (data URL, downscaled) or null = theme gradient.
  wallpaper: null,
  wallpaperDim: 0.62, // 0..0.92 overlay darkness over the image
  wallpaperBlur: 0, // px 0..24
  surfaceAlpha: 0.94, // 0.45..1 cards/bars opacity
};

const LS_KEY = 'safa-appearance-v2';

export function loadAppearance() {
  try {
    const raw = localStorage.getItem(LS_KEY);
    if (!raw) return { ...DEFAULT_APPEARANCE };
    const parsed = JSON.parse(raw);
    return {
      ...DEFAULT_APPEARANCE,
      ...parsed,
      wallpaperDim: clampNum(parsed.wallpaperDim, 0, 0.92, DEFAULT_APPEARANCE.wallpaperDim),
      wallpaperBlur: clampNum(parsed.wallpaperBlur, 0, 24, DEFAULT_APPEARANCE.wallpaperBlur),
      surfaceAlpha: clampNum(parsed.surfaceAlpha, 0.45, 1, DEFAULT_APPEARANCE.surfaceAlpha),
    };
  } catch {
    return { ...DEFAULT_APPEARANCE };
  }
}

export function saveAppearance(a) {
  try {
    localStorage.setItem(LS_KEY, JSON.stringify(a));
  } catch {
    // Quota exceeded (large wallpaper): persist everything except the image.
    try {
      localStorage.setItem(LS_KEY, JSON.stringify({ ...a, wallpaper: null }));
    } catch {
      /* storage unavailable */
    }
  }
}

function clampNum(v, min, max, fallback) {
  const n = Number(v);
  return Number.isFinite(n) ? Math.min(max, Math.max(min, n)) : fallback;
}

/** Apply a theme + user appearance settings as CSS custom properties. */
export function applyAppearance(a) {
  const theme = THEMES.find((t) => t.id === a.themeId) || THEMES[0];
  const root = document.documentElement;
  for (const [k, v] of Object.entries(theme.vars)) root.style.setProperty(k, v);
  root.style.setProperty('--surface-alpha', String(a.surfaceAlpha));
  root.style.setProperty('--bg-dim', String(a.wallpaperDim));
  root.style.setProperty('--bg-blur', `${a.wallpaperBlur}px`);
  root.style.colorScheme = 'dark';
  return theme;
}

/**
 * Downscale a picked image file to a JPEG data URL (max 1280px) so it can be
 * persisted in localStorage and used as the app-wide background.
 */
export function fileToWallpaperDataUrl(file) {
  return new Promise((resolve, reject) => {
    const url = URL.createObjectURL(file);
    const img = new Image();
    img.onload = () => {
      try {
        const max = 1280;
        const scale = Math.min(1, max / Math.max(img.width, img.height));
        const w = Math.max(1, Math.round(img.width * scale));
        const h = Math.max(1, Math.round(img.height * scale));
        const canvas = document.createElement('canvas');
        canvas.width = w;
        canvas.height = h;
        canvas.getContext('2d').drawImage(img, 0, 0, w, h);
        URL.revokeObjectURL(url);
        resolve(canvas.toDataURL('image/jpeg', 0.82));
      } catch (e) {
        URL.revokeObjectURL(url);
        reject(e);
      }
    };
    img.onerror = (e) => {
      URL.revokeObjectURL(url);
      reject(e);
    };
    img.src = url;
  });
}
