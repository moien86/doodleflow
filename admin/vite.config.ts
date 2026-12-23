import react from '@vitejs/plugin-react'
import { defineConfig } from 'vite'

export default defineConfig({
  plugins: [react()],
  build: { assetsInlineLimit: 0, chunkSizeWarningLimit: 900 },
  // For development: the server from ../server with PUBLIC_URL=http://localhost:5173
  server: { proxy: { '/api': 'http://127.0.0.1:4310' } },
})
