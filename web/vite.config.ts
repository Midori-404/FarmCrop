/// <reference types="vitest/config" />
import react from '@vitejs/plugin-react'
import { defineConfig } from 'vite'

export default defineConfig({
  plugins: [react()],
  // Relative paths so the site works at https://<user>.github.io/<repo>/
  base: './',
  // ../i18n is shared with the phone app.
  server: { fs: { allow: ['..'] } },
  define: {
    __APP_VERSION__: JSON.stringify(process.env.FARMCROP_WEB_VERSION ?? 'dev'),
  },
  test: {
    environment: 'jsdom',
    setupFiles: ['./src/test/setup.ts'],
  },
})
