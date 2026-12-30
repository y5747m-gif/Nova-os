/** @type {import('tailwindcss').Config} */
// Sound ASO | Safa — BRAND.md v2. Colour *names* stay stable across the app
// (abyss/gold/sea) but their values are CSS variables from theme.js, so the
// six themes + user wallpaper/transparency recolour everything at runtime.
const rgbVar = (name) => `rgb(var(${name}) / <alpha-value>)`;

export default {
  content: ['./index.html', './src/**/*.{js,jsx}'],
  theme: {
    extend: {
      colors: {
        abyss: {
          950: rgbVar('--bg-rgb'),
          900: rgbVar('--deep-rgb'),
          850: rgbVar('--surface-rgb'),
          800: rgbVar('--raised-rgb'),
          700: rgbVar('--raised-rgb'),
          600: rgbVar('--raised-rgb'),
          500: rgbVar('--accent2-rgb'),
        },
        gold: {
          300: rgbVar('--accent-soft-rgb'),
          400: rgbVar('--accent-soft-rgb'),
          500: rgbVar('--accent-rgb'),
          600: rgbVar('--accent-rgb'),
          700: rgbVar('--accent-deep-rgb'),
        },
        sea: {
          300: rgbVar('--accent2-soft-rgb'),
          400: rgbVar('--accent2-rgb'),
          500: rgbVar('--accent2-rgb'),
        },
      },
      fontFamily: {
        sans: [
          'Cairo',
          'Tajawal',
          'Segoe UI',
          'Tahoma',
          'system-ui',
          'sans-serif',
        ],
      },
      boxShadow: {
        gold: '0 1px 2px rgba(0,0,0,0.4)',
        card: '0 10px 32px rgba(0,0,0,0.35)',
        glow: 'none',
      },
      keyframes: {
        wave: {
          '0%, 100%': { transform: 'scaleY(0.35)' },
          '50%': { transform: 'scaleY(1)' },
        },
        floaty: {
          '0%, 100%': { transform: 'translateY(0)' },
          '50%': { transform: 'translateY(-6px)' },
        },
        shimmer: {
          '0%': { backgroundPosition: '200% 0' },
          '100%': { backgroundPosition: '-200% 0' },
        },
      },
      animation: {
        wave: 'wave 1.1s ease-in-out infinite',
        floaty: 'floaty 5s ease-in-out infinite',
        shimmer: 'shimmer 2.2s linear infinite',
      },
    },
  },
  plugins: [],
};
