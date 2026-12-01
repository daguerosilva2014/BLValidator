import { defineConfig } from 'vite'
import react from '@vitejs/plugin-react'

export default defineConfig({
  plugins: [react()],
  server: {
    // En desarrollo el navegador habla con Vite y Vite reenvía /api al backend: no hace falta CORS.
    proxy: {
      '/api': 'http://localhost:8080',
    },
  },
})
