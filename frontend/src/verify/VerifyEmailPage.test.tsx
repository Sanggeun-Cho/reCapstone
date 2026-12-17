import { screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { http, HttpResponse } from 'msw'
import { describe, expect, it } from 'vitest'
import { routes } from '../app/routes'
import { csrfHandler, problem } from '../test/api'
import { renderRoutes } from '../test/render'
import { server } from '../test/server'

const VERIFY = '*/api/v1/auth/email-verification'
const RESEND = '*/api/v1/auth/email-verification/resend'

describe('이메일 인증 화면', () => {
  it('FE1-05: 올바른 token으로 들어오면 인증을 호출하고 "인증됐어요"와 로그인 이동 버튼을 보여 준다', async () => {
    // 근거: 이슈 #56 FE1-05, 정책 7.1
    // given
    let body: unknown
    server.use(
      csrfHandler,
      http.post(VERIFY, async ({ request }) => {
        body = await request.json()
        return HttpResponse.json({ status: 'ACTIVE' })
      }),
    )

    // when
    renderRoutes(routes, '/verify-email?token=abc123')

    // then
    expect(await screen.findByText(/인증됐어요/)).toBeInTheDocument()
    expect(screen.getByRole('link', { name: '로그인하러 가기' })).toHaveAttribute('href', '/login')
    expect(body).toEqual({ token: 'abc123' })
  })

  it('FE1-05: 인증 요청은 token 하나당 한 번만 보낸다(일회용 token이라 두 번 보내면 실패한다)', async () => {
    // 근거: 이슈 #56 FE1-05 (정책 7.1 token은 한 번만 쓸 수 있다. React StrictMode의 이중 실행을 막는 확인을 더함)
    // given
    let calls = 0
    server.use(
      csrfHandler,
      http.post(VERIFY, () => {
        calls += 1
        return HttpResponse.json({ status: 'ACTIVE' })
      }),
    )

    // when
    renderRoutes(routes, '/verify-email?token=abc123')
    await screen.findByText(/인증됐어요/)

    // then
    expect(calls).toBe(1)
  })

  it('FE1-06: INVALID_TOKEN이면 만료 안내와 다시 받기 폼이 나오고, 이메일을 내면 재발송을 호출한다', async () => {
    // 근거: 이슈 #56 FE1-06, 정책 7.1
    // given
    let resendBody: unknown
    server.use(
      csrfHandler,
      http.post(VERIFY, () => problem(400, 'INVALID_TOKEN', '링크 만료')),
      http.post(RESEND, async ({ request }) => {
        resendBody = await request.json()
        return new HttpResponse(null, { status: 202 })
      }),
    )
    const user = userEvent.setup()

    // when
    renderRoutes(routes, '/verify-email?token=expired')

    // then
    expect(await screen.findByText(/링크가 유효하지 않거나 만료/)).toBeInTheDocument()
    await user.type(screen.getByLabelText('이메일'), 'sangeun@example.com')
    await user.click(screen.getByRole('button', { name: '인증 메일 다시 받기' }))
    expect(await screen.findByText(/메일을 보냈어요/)).toBeInTheDocument()
    expect(resendBody).toEqual({ email: 'sangeun@example.com' })
  })

  it('FE1-06: token 없이 들어오면(다시 받기 링크로 온 경우) 다시 받기 폼만 보인다', async () => {
    // 근거: 이슈 #56 FE1-04·FE1-11 "인증 메일 다시 받기 링크"가 가는 곳 (명세에 없는 진입 경로를 더함)
    // given / when
    renderRoutes(routes, '/verify-email')

    // then
    expect(await screen.findByLabelText('이메일')).toBeInTheDocument()
    expect(screen.getByRole('button', { name: '인증 메일 다시 받기' })).toBeInTheDocument()
  })
})
