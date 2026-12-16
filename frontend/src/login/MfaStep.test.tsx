import { screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { http, HttpResponse } from 'msw'
import { describe, expect, it, vi } from 'vitest'
import { csrfHandler, LOGIN_OK, problem } from '../test/api'
import { renderWithQuery } from '../test/render'
import { server } from '../test/server'
import { MfaStep } from './MfaStep'

const MFA = '*/api/v1/auth/login/mfa'

async function submit(code: string) {
  const user = userEvent.setup()
  await user.type(screen.getByLabelText('인증 코드'), code)
  await user.click(screen.getByRole('button', { name: '확인' }))
}

describe('로그인 코드 입력 단계', () => {
  it('FE1-12: 올바른 코드를 보내면 로그인 결과를 onVerified로 넘긴다', async () => {
    // 근거: 이슈 #56 FE1-12, 정책 7.2, 7.3
    // given
    let body: unknown
    server.use(
      csrfHandler,
      http.post(MFA, async ({ request }) => {
        body = await request.json()
        return HttpResponse.json(LOGIN_OK)
      }),
    )
    const onVerified = vi.fn()
    renderWithQuery(<MfaStep onVerified={onVerified} onExpired={vi.fn()} />)

    // when
    await submit('123456')

    // then
    await vi.waitFor(() => expect(onVerified).toHaveBeenCalledWith(LOGIN_OK))
    expect(body).toEqual({ code: '123456' })
  })

  it('FE1-12: 틀린 코드(INVALID_MFA_CODE)는 오류를 보이고 입력 칸을 비운 채 다시 입력받는다', async () => {
    // 근거: 이슈 #56 FE1-12 "INVALID_MFA_CODE는 재입력"
    // given
    server.use(csrfHandler, http.post(MFA, () => problem(401, 'INVALID_MFA_CODE', '코드 오류')))
    const onExpired = vi.fn()
    renderWithQuery(<MfaStep onVerified={vi.fn()} onExpired={onExpired} />)

    // when
    await submit('000000')

    // then
    expect(await screen.findByRole('alert')).toHaveTextContent('인증 코드가 올바르지 않습니다.')
    expect(screen.getByLabelText('인증 코드')).toHaveValue('')
    expect(onExpired).not.toHaveBeenCalled()
  })

  it('FE1-12: 세션 만료(MFA_SESSION_EXPIRED)는 onExpired로 로그인 단계 복귀를 알린다', async () => {
    // 근거: 이슈 #56 FE1-12 "MFA_SESSION_EXPIRED는 로그인 단계로 복귀"
    // given
    server.use(csrfHandler, http.post(MFA, () => problem(401, 'MFA_SESSION_EXPIRED', '시간 초과')))
    const onExpired = vi.fn()
    renderWithQuery(<MfaStep onVerified={vi.fn()} onExpired={onExpired} />)

    // when
    await submit('123456')

    // then
    await vi.waitFor(() => expect(onExpired).toHaveBeenCalledTimes(1))
  })

  it('FE1-12: 423이면 잠금 안내를 보이고 onExpired를 부르지 않는다', async () => {
    // 근거: 이슈 #56 화면 설계 "ACCOUNT_LOCKED·423(unlockAt 시각 표시)" (명세에 없는 실패 경로를 더함)
    // given
    server.use(
      csrfHandler,
      http.post(MFA, () => problem(423, 'ACCOUNT_LOCKED', '잠김', { unlockAt: '2999-12-17T05:30:00Z' })),
    )
    const onExpired = vi.fn()
    renderWithQuery(<MfaStep onVerified={vi.fn()} onExpired={onExpired} />)

    // when
    await submit('123456')

    // then
    expect(await screen.findByRole('alert')).toHaveTextContent(/잠금 해제.*14:30/)
    expect(onExpired).not.toHaveBeenCalled()
  })
})
