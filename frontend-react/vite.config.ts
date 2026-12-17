/**
 * [Vite 설정] 개발 서버(npm run dev) 설정.
 * 핵심은 proxy: 브라우저는 항상 localhost:5173 하나만 호출하고, Vite 가 경로를 보고 각 서버로 대신 전달한다.
 *    /api/**  →  Java  (8080)      /ai/**  →  Python (8000)
 * → 브라우저 입장에서는 같은 출처라서 CORS 문제가 생기지 않는다.
 */
import { defineConfig } from 'vite'
import react from '@vitejs/plugin-react'

// 개발 서버 프록시: 브라우저는 5173 하나만 바라보고, API 는 각 서비스로 전달된다.
export default defineConfig({
  plugins: [react()],
  server: {
    port: 5173,
    proxy: {
      '/api': 'http://localhost:8080', // Java (Spring Boot)
      '/ai': 'http://localhost:8000',  // Python (FastAPI)
    },
  },
})
