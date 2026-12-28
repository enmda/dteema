import react from '@vitejs/plugin-react';
import { defineConfig, type Plugin } from 'vite';

// Forwards to the backend, avoids CORS
const backend = process.env.BACKEND_URL ?? 'http://localhost:8080';
const proxy = {
  '/api': { target: backend },
  '/ws': { target: backend, ws: true },
};

// Blocks injected scripts
const contentSecurityPolicy: Plugin = {
  name: 'content-security-policy',
  apply: 'build',
  transformIndexHtml: () => [
    {
      tag: 'meta',
      injectTo: 'head-prepend',
      attrs: {
        'http-equiv': 'Content-Security-Policy',
        content:
          "default-src 'none'; script-src 'self' 'wasm-unsafe-eval'; style-src 'self'; img-src 'self' data:; connect-src 'self'; base-uri 'none'; form-action 'none'",
      },
    },
  ],
};

export default defineConfig({
  plugins: [react(), contentSecurityPolicy],
  // Keeps the .wasm file
  optimizeDeps: { exclude: ['@dtelecom/vodozemac-wasm'] },
  server: { proxy },
  preview: { proxy },
});
