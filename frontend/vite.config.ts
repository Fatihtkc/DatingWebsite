import { fileURLToPath, URL } from 'node:url';
import react from '@vitejs/plugin-react';
import { defineConfig } from 'vitest/config';

export default defineConfig({
  plugins: [react()],
  resolve: {
    alias: { '@': fileURLToPath(new URL('./src', import.meta.url)) },
  },
  // The backend's CORS config only allows http://localhost:3000 (app.cors.allowed-origins),
  // so the dev server must own that exact port. Open the app via "localhost", not 127.0.0.1.
  server: { port: 3000, strictPort: true },
  build: {
    rollupOptions: {
      output: {
        // Libraries change less often than the app: a separate chunk stays cached across app releases.
        manualChunks(id) {
          if (!id.includes('node_modules')) return undefined;
          if (/[\\/]node_modules[\\/](react|react-dom|react-router|scheduler)[\\/]/.test(id)) return 'react';
          // The Firebase SDK is loaded only when push is used (features/push/firebaseSdk.ts): its own lazy chunk.
          if (/[\\/]node_modules[\\/](firebase|@firebase|idb)[\\/]/.test(id)) return 'firebase';
          // The emoji data is loaded when the chat's emoji picker first opens (features/chat/emoji): its own lazy chunk.
          const emojiLanguage = /[\\/]node_modules[\\/]emojibase-data[\\/](\w+)[\\/]/.exec(id)?.[1];
          if (emojiLanguage) return `emoji-data-${emojiLanguage}`;
          return 'vendor';
        },
      },
    },
  },
  test: {
    environment: 'jsdom',
    setupFiles: ['./vitest.setup.ts'],
    css: false,
  },
});
