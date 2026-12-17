import { http, HttpResponse } from 'msw'
import type { Me } from '../app/auth'

/** 백엔드 오류 응답(ProblemDetail) 모양. */
export function problem(status: number, code: string, detail = '오류', extra: Record<string, unknown> = {}) {
  return HttpResponse.json(
    { type: 'about:blank', title: 'Error', status, code, detail, ...extra },
    { status, headers: { 'Content-Type': 'application/problem+json' } },
  )
}

/** 변경 요청 앞에서 부르는 CSRF 발급 응답. 테스트마다 server.use(csrfHandler)로 붙인다. */
export const csrfHandler = http.get('*/api/v1/auth/csrf', () =>
  HttpResponse.json({ headerName: 'X-XSRF-TOKEN', cookieName: 'XSRF-TOKEN' }),
)

export const ME: Me = {
  id: 1,
  email: 'sangeun@example.com',
  name: '조상근',
  workPhone: '010-1234-5678',
  notificationMailEnabled: true,
  twoFactorEnabled: false,
  role: 'USER',
  createdAt: '2026-12-01T00:00:00Z',
}

export const LOGIN_OK = {
  mfaRequired: false,
  twoFactorSetupRequired: false,
  user: { id: 1, email: ME.email, name: ME.name, role: 'USER' },
}
