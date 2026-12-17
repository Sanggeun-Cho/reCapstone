import { defineConfig, loadEnv } from 'vite'
import { configDefaults } from 'vitest/config'
import react from '@vitejs/plugin-react'

// 개발 서버는 /api 요청을 백엔드로 넘긴다. 같은 출처로 보이게 해서 세션 쿠키와 CSRF 쿠키가 그대로 오간다.
// 백엔드 주소는 BACKEND_URL(기본 http://localhost:8080)로 바꾼다. VITE_ 접두어가 아니므로 번들에 들어가지 않는다.
export default defineConfig(({ mode }) => {
  const env = loadEnv(mode, process.cwd(), '')
  const backend = env.BACKEND_URL || 'http://localhost:8080'
  return {
    plugins: [react()],
    server: {
      port: 5173,
      proxy: {
        '/api': { target: backend, changeOrigin: false },
      },
    },
    test: {
      environment: 'jsdom',
      setupFiles: ['./src/test/setup.ts'],
      css: false,
      // Playwright 종단 테스트(e2e/)는 npm run e2e로만 돈다
      exclude: [...configDefaults.exclude, 'e2e/**'],
      // 화면 전체를 렌더링하는 테스트가 많아 병렬 실행 때 5초를 넘기는 경우가 있다
      testTimeout: 15_000,
      restoreMocks: true,
    },
  }
})
