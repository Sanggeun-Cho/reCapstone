import { screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { http, HttpResponse } from 'msw'
import { describe, expect, it } from 'vitest'
import { routes } from '../app/routes'
import { csrfHandler, LOGIN_OK, ME, problem } from '../test/api'
import { renderRoutes } from '../test/render'
import { server } from '../test/server'

const LOGIN = '*/api/v1/auth/login'
const ME_URL = '*/api/v1/users/me'

async function submitLogin(password = 'password123') {
  const user = userEvent.setup()
  await user.type(await screen.findByLabelText('이메일'), 'sangeun@example.com')
  await user.type(screen.getByLabelText('비밀번호'), password)
  await user.click(screen.getByRole('button', { name: '로그인' }))
}

describe('로그인 화면', () => {
  it('FE1-07: 2단계 인증이 꺼져 있으면 로그인 성공 뒤 대시보드로 이동한다', async () => {
    // 근거: 이슈 #56 FE1-07, 정책 7.2
    // given
    let body: unknown
    server.use(
      csrfHandler,
      http.post(LOGIN, async ({ request }) => {
        body = await request.json()
        return HttpResponse.json(LOGIN_OK)
      }),
      http.get(ME_URL, () => HttpResponse.json(ME)),
    )
    const { router } = renderRoutes(routes, '/login')

    // when
    await submitLogin()

    // then
    expect(await screen.findByRole('heading', { name: '대시보드' })).toBeInTheDocument()
    expect(router.state.location.pathname).toBe('/')
    expect(body).toEqual({ email: 'sangeun@example.com', password: 'password123' })
  })

  it('FE1-07: 보호 경로에서 로그인 화면으로 온 사용자는 로그인 뒤 원래 가려던 경로로 돌아간다', async () => {
    // 근거: 이슈 #56 FE1-07, 이슈 #55 RequireAuth가 state.from에 담아 둔 경로 (명세에 없는 흐름을 더함)
    // given: 처음 /users/me는 401, 로그인한 뒤에는 200
    let loggedIn = false
    server.use(
      csrfHandler,
      http.post(LOGIN, () => {
        loggedIn = true
        return HttpResponse.json(LOGIN_OK)
      }),
      http.get(ME_URL, () => (loggedIn ? HttpResponse.json(ME) : problem(401, 'UNAUTHENTICATED', '로그인 필요'))),
    )
    const { router } = renderRoutes(routes, '/groups')

    // when
    await submitLogin()

    // then
    expect(await screen.findByRole('heading', { name: '그룹' })).toBeInTheDocument()
    expect(router.state.location.pathname).toBe('/groups')
  })

  it('FE1-07: 운영자가 2단계 인증을 아직 켜지 않았으면(twoFactorSetupRequired) 로그인 뒤 보안 화면으로 보낸다', async () => {
    // 근거: 이슈 #56 FE1-07, 정책 10.2 제2항 (명세에 없는 분기를 더함)
    // given
    server.use(
      csrfHandler,
      http.post(LOGIN, () =>
        HttpResponse.json({ ...LOGIN_OK, twoFactorSetupRequired: true, user: { ...LOGIN_OK.user, role: 'OPERATOR' } }),
      ),
      http.get(ME_URL, () => HttpResponse.json({ ...ME, role: 'OPERATOR' })),
      http.get('*/api/v1/auth/sessions', () => HttpResponse.json([])),
    )
    const { router } = renderRoutes(routes, '/login')

    // when
    await submitLogin()

    // then
    expect(await screen.findByRole('heading', { name: '보안' })).toBeInTheDocument()
    expect(router.state.location.pathname).toBe('/me/security')
  })

  it('FE1-08: 로그인 응답이 코드를 요구하면(mfaRequired) 코드 입력 단계로 바뀐다', async () => {
    // 근거: 이슈 #56 FE1-08, 정책 7.2, 7.3
    // given
    server.use(
      csrfHandler,
      http.post(LOGIN, () => HttpResponse.json({ mfaRequired: true, twoFactorSetupRequired: false })),
    )
    renderRoutes(routes, '/login')

    // when
    await submitLogin()

    // then
    expect(await screen.findByLabelText('인증 코드')).toBeInTheDocument()
    expect(screen.queryByLabelText('비밀번호')).not.toBeInTheDocument()
  })

  it('FE1-09: 401 INVALID_CREDENTIALS이면 오류 메시지를 보이고 비밀번호 칸을 비운다', async () => {
    // 근거: 이슈 #56 FE1-09, 정책 7.2
    // given
    server.use(csrfHandler, http.post(LOGIN, () => problem(401, 'INVALID_CREDENTIALS', '자격 증명 오류')))
    renderRoutes(routes, '/login')

    // when
    await submitLogin()

    // then
    expect(await screen.findByRole('alert')).toHaveTextContent('이메일 또는 비밀번호가 올바르지 않습니다.')
    expect(screen.getByLabelText('비밀번호')).toHaveValue('')
    expect(screen.getByLabelText('이메일')).toHaveValue('sangeun@example.com')
  })

  it('FE1-10: 423과 unlockAt이면 잠금 해제 시각(KST)을 보이고 제출 버튼을 비활성화한다', async () => {
    // 근거: 이슈 #56 FE1-10, 정책 7.2 (연속 5회 실패 시 15분 잠금)
    // given: 2999-12-17T05:30:00Z = KST 14:30 (아직 잠겨 있는 먼 미래 시각)
    server.use(
      csrfHandler,
      http.post(LOGIN, () => problem(423, 'ACCOUNT_LOCKED', '잠김', { unlockAt: '2999-12-17T05:30:00Z' })),
    )
    renderRoutes(routes, '/login')

    // when
    await submitLogin()

    // then
    expect(await screen.findByRole('alert')).toHaveTextContent(/잠금 해제.*14:30/)
    expect(screen.getByRole('button', { name: '로그인' })).toBeDisabled()
  })

  it('FE1-11: 403 EMAIL_NOT_VERIFIED이면 인증 메일 다시 받기 링크를 보여 준다', async () => {
    // 근거: 이슈 #56 FE1-11, 정책 7.1
    // given
    server.use(csrfHandler, http.post(LOGIN, () => problem(403, 'EMAIL_NOT_VERIFIED', '인증 필요')))
    renderRoutes(routes, '/login')

    // when
    await submitLogin()

    // then
    expect(await screen.findByRole('alert')).toHaveTextContent('이메일 인증을 마쳐야 로그인할 수 있습니다.')
    expect(screen.getByRole('link', { name: '인증 메일 다시 받기' })).toHaveAttribute('href', '/verify-email')
  })

  it('FE1-11: 403 ACCOUNT_SUSPENDED이면 정지 안내를 보여 준다', async () => {
    // 근거: 이슈 #56 화면 설계 "로그인 오류: ACCOUNT_SUSPENDED" (명세에 없는 실패 경로를 더함)
    // given
    server.use(csrfHandler, http.post(LOGIN, () => problem(403, 'ACCOUNT_SUSPENDED', '정지')))
    renderRoutes(routes, '/login')

    // when
    await submitLogin()

    // then
    expect(await screen.findByRole('alert')).toHaveTextContent('이용이 정지된 계정입니다.')
  })

  it('FE1-12: 코드 단계에서 MFA_SESSION_EXPIRED가 오면 로그인 단계로 돌아가 안내를 보여 준다', async () => {
    // 근거: 이슈 #56 FE1-12 "MFA_SESSION_EXPIRED는 로그인부터 다시" (LoginPage 쪽 확인)
    // given
    server.use(
      csrfHandler,
      http.post(LOGIN, () => HttpResponse.json({ mfaRequired: true, twoFactorSetupRequired: false })),
      http.post('*/api/v1/auth/login/mfa', () => problem(401, 'MFA_SESSION_EXPIRED', '시간 초과')),
    )
    const user = userEvent.setup()
    renderRoutes(routes, '/login')
    await submitLogin()

    // when
    await user.type(await screen.findByLabelText('인증 코드'), '123456')
    await user.click(screen.getByRole('button', { name: '확인' }))

    // then
    const page = await screen.findByRole('main')
    expect(await within(page).findByLabelText('비밀번호')).toBeInTheDocument()
    expect(within(page).getByRole('alert')).toHaveTextContent('인증 시간이 지났습니다. 다시 로그인하세요.')
  })
})
