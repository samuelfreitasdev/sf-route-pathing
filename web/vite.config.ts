import tailwindcss from '@tailwindcss/vite'
import vue from '@vitejs/plugin-vue'
import { defineConfig } from 'vite'

export default defineConfig({
  plugins: [vue(), tailwindcss()],
  server: {
    port: 5173,
    proxy: {
      '/api': {
        target: process.env.API_URL ?? 'http://localhost:8080',
        // local development only: `make web-dev` sends your key, so you do not have to type it
        headers: process.env.API_KEY ? { 'x-api-key': process.env.API_KEY } : undefined,
      },
    },
  },
})
