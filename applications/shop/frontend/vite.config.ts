import { fileURLToPath, URL } from 'node:url'
import { defineConfig } from 'vite'
import vue from '@vitejs/plugin-vue'

const backend = 'http://localhost:8080'
const management = 'http://localhost:9091'
const proxy = {
  '/api': { target: backend, changeOrigin: true },
  '/actuator': { target: management, changeOrigin: true },
}

export default defineConfig({
  plugins: [vue()],
  build: {
    rollupOptions: {
      input: {
        store: fileURLToPath(new URL('./index.html', import.meta.url)),
        admin: fileURLToPath(new URL('./admin.html', import.meta.url)),
      },
    },
  },
  server: {
    port: 5173,
    proxy,
  },
  preview: {
    port: 4173,
    proxy,
  },
})
