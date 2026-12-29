import { defineConfig } from 'vite';
import react from '@vitejs/plugin-react';

// In production the API is reached via VITE_API_URL (see .env.example).
// In dev the proxy forwards /api to the local backend on :8000, so
// relative URLs work everywhere (including Arena's live preview).
export default defineConfig({
  plugins: [react()],
  server: {
    host: '0.0.0.0',
    port: 5173,
    allowedHosts: true,
    proxy: {
      '/api': {
        target: 'http://127.0.0.1:8000',
        changeOrigin: true,
      },
    },
  },
  preview: {
    host: '0.0.0.0',
    port: 4173,
  },
});
