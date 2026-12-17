import { defineConfig } from '@playwright/test'

// 핵심 흐름 종단 테스트 한 개. 로컬 백엔드(8080)와 mailpit(8025)이 떠 있어야 하고, CI에서는 돌리지 않는다(npm run e2e).
// 백엔드는 APP_FRONTEND_URL=http://localhost:5173 으로 띄워 메일 링크가 개발 서버를 가리키게 한다.
export default defineConfig({
  testDir: './e2e',
  timeout: 120_000,
  fullyParallel: false,
  workers: 1,
  reporter: 'list',
  use: { baseURL: 'http://localhost:5173', trace: 'retain-on-failure' },
  webServer: { command: 'npm run dev', url: 'http://localhost:5173', reuseExistingServer: true },
})
