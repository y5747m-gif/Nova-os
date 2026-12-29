/** @type {import('tailwindcss').Config} */
// Safa design system: deep abyss blue + gold star (Aso-style premium dark).
export default {
  content: ['./index.html', './src/**/*.{js,jsx}'],
  theme: {
    extend: {
      colors: {
        abyss: {
          950: '#040914',
          900: '#071021',
          850: '#0a1730',
          800: '#0d1f42',
          700: '#14305f',
          600: '#1c4385',
          500: '#2b5cb3',
        },
        gold: {
          300: '#ffe9a8',
          400: '#ffd66b',
          500: '#f5c33c',
          600: '#d9a521',
          700: '#b8861a',
        },
        sea: {
          300: '#7fd4ff',
          400: '#3fb6f2',
          500: '#1899d6',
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
        gold: '0 0 24px rgba(245,195,60,0.35), 0 8px 32px rgba(0,0,0,0.45)',
        card: '0 12px 40px rgba(0,0,0,0.45)',
        glow: '0 0 32px rgba(63,182,242,0.25)',
      },
      keyframes: {
        wave: {
          '0%, 100%': { transform: 'scaleY(0.35)' },
          '50%': { transform: 'scaleY(1)' },
        },
        floaty: {
          '0%, 100%': { transform: 'translateY(0)' },
          '50%': { transform: 'translateY(-8px)' },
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
