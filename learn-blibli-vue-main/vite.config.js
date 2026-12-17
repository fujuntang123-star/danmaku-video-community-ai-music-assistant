import vue from '@vitejs/plugin-vue'
import { defineConfig } from 'vite'

// https://vite.dev/config/
export default defineConfig({
  plugins: [vue()],
  server: {
    proxy: {
      '/api': {
        target: 'http://127.0.0.1:8080',
        changeOrigin: true,
        rewrite: (path) => path.replace(/^\/api/, ''),
      },
        // 聊天长连接代理，保留后端要求的 /ws/chat 路径
      '/ws': {
        target: 'http://127.0.0.1:8080',
        changeOrigin: true,
        ws: true,
      },
      '/music-api': {
      target: 'http://127.0.0.1:8082',
      changeOrigin: true,
      rewrite: (path) => path.replace(/^\/music-api/, '')
    },
    },
  },
})
