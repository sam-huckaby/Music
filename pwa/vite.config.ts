import react from '@vitejs/plugin-react'
import { fileURLToPath } from 'node:url'
import { defineConfig } from 'vite'

export default defineConfig({
  root: fileURLToPath(new URL('.', import.meta.url)),
  base: '/pwa/',
  plugins: [{
    name: 'pwa-local-fonts',
    enforce: 'pre',
    transform(source, id) {
      if (id.endsWith('/src/index.css')) return source.replace(/^@import url\('https:\/\/fonts\.googleapis\.com\/[^']+'\);\s*/, '')
    },
  }, react()],
  resolve: { dedupe: ['react', 'react-dom', 'react-router-dom', '@tanstack/react-query'] },
  build: { outDir: 'dist', emptyOutDir: true },
})
