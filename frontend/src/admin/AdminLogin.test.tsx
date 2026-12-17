import { screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { http, HttpResponse } from 'msw'
import { describe, expect, it } from 'vitest'
import { routes } from '../app/routes'
import { OPERATOR_ME, OVERVIEW_URL, overview, record, TRENDS_URL, trends } from '../test/adminApi'
import { csrfHandler, problem } from '../test/api'
import { renderRoutes } from '../test/render'
import { server } from '../test/server'

const LOGIN = '*/api/v1/auth/login'
const MFA = '*/api/v1/auth/login/mfa'
const OPERATOR_USER = { id: 1, email: OPERATOR_ME.email, name: OPERATOR_ME.name, role: 'OPERATOR' }

async function submitCredentials() {
  const user = userEvent.setup()
  await user.type(await screen.findByLabelText('이메일'), 'op@example.com')
  await user.type(screen.getByLabelText('비밀번호'), 'operatorpw1')
  await user.click(screen.getByRole('button', { name: '로그인' }))
  return user
}

describe('운영자 로그인 화면', () => {
  it('FE9-02: 비밀번호 다음에 인증 코드를 입력하고 성공하면 /admin으로 이동한다', async () => {
    // 근거: 이슈 #64 FE9-02, 정책 10.2 (2단계 인증 필수)
    // given
    server.use(
      csrfHandler,
      http.get('*/api/v1/users/me', () => HttpResponse.json(OPERATOR_ME)),
      http.get(OVERVIEW_URL, () => HttpResponse.json(overview())),
      http.get(TRENDS_URL, () => HttpResponse.json(trends())),
    )
    const loginCalls = record('post', LOGIN, () => HttpResponse.json({ mfaRequired: true, twoFactorSetupRequired: false }))
    const mfaCalls = record('post', MFA, () => HttpResponse.json({ mfaRequired: false, twoFactorSetupRequired: false, user: OPERATOR_USER }))
    const { router } = renderRoutes(routes, '/admin/login')

    // when: 비밀번호를 보내고, 이어서 인증 코드를 보낸다
    const user = await submitCredentials()
    await user.type(await screen.findByLabelText('인증 코드'), '123456')
    await user.click(screen.getByRole('button', { name: '확인' }))

    // then
    expect(await screen.findByRole('navigation', { name: '운영 메뉴' })).toBeInTheDocument()
    expect(router.state.location.pathname).toBe('/admin')
    expect(loginCalls[0]?.body).toEqual({ email: 'op@example.com', password: 'operatorpw1' })
    expect(mfaCalls[0]?.body).toEqual({ code: '123456' })
  })

  it('FE9-02: 인증 코드가 틀리면 오류를 보여 주고 이동하지 않는다', async () => {
    // 근거: 이슈 #64 FE9-02 (명세에 없는 실패 경로를 더함), 정책 7.2
    // given
    server.use(
      csrfHandler,
      http.post(LOGIN, () => HttpResponse.json({ mfaRequired: true, twoFactorSetupRequired: false })),
      http.post(MFA, () => problem(401, 'INVALID_MFA_CODE', '코드 불일치')),
    )
    const { router } = renderRoutes(routes, '/admin/login')

    // when
    const user = await submitCredentials()
    await user.type(await screen.findByLabelText('인증 코드'), '000000')
    await user.click(screen.getByRole('button', { name: '확인' }))

    // then
    expect(await screen.findByRole('alert')).toHaveTextContent('인증 코드가 올바르지 않습니다')
    expect(router.state.location.pathname).toBe('/admin/login')
  })

  it('FE9-03: 2단계 인증을 등록하지 않은 운영자는 등록 안내와 설정 이동 링크를 본다', async () => {
    // 근거: 이슈 #64 FE9-03, 정책 10.2 `OPERATOR_TWO_FACTOR_REQUIRED`
    // given: 로그인은 되지만 twoFactorSetupRequired로 응답한다
    server.use(
      csrfHandler,
      http.post(LOGIN, () => HttpResponse.json({ mfaRequired: false, twoFactorSetupRequired: true, user: OPERATOR_USER })),
    )
    const { router } = renderRoutes(routes, '/admin/login')

    // when
    await submitCredentials()

    // then
    expect(await screen.findByRole('alert')).toHaveTextContent('2단계 인증을 먼저 등록')
    expect(screen.getByRole('link', { name: '2단계 인증 등록' })).toHaveAttribute('href', '/me/security')
    expect(router.state.location.pathname).toBe('/admin/login')
  })
})
