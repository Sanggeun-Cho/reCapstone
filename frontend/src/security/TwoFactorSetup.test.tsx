import { screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { http, HttpResponse } from 'msw'
import { describe, expect, it, vi } from 'vitest'
import { csrfHandler, problem } from '../test/api'
import { renderWithQuery } from '../test/render'
import { server } from '../test/server'
import { TwoFactorSetup } from './TwoFactorSetup'

const SETUP = '*/api/v1/users/me/2fa/setup'
const ENABLE = '*/api/v1/users/me/2fa/enable'
const SETUP_RES = { otpauthUri: 'otpauth://totp/inggyejeom:sangeun@example.com?secret=JBSWY3DPEHPK3PXP', secret: 'JBSWY3DPEHPK3PXP' }

describe('2단계 인증 설정', () => {
  it('FE1-18: 설정을 시작하면 등록 정보를 보이고, 코드가 맞으면 복구 코드를 한 번만 보여 준 뒤 닫는다', async () => {
    // 근거: 이슈 #56 FE1-18, 정책 7.3
    // given
    let enableBody: unknown
    server.use(
      csrfHandler,
      http.post(SETUP, () => HttpResponse.json(SETUP_RES)),
      http.post(ENABLE, async ({ request }) => {
        enableBody = await request.json()
        return HttpResponse.json({ recoveryCodes: ['aaaa-1111', 'bbbb-2222'] })
      }),
    )
    const onEnabled = vi.fn()
    const user = userEvent.setup()
    renderWithQuery(<TwoFactorSetup onEnabled={onEnabled} />)

    // when: 설정 시작
    await user.click(screen.getByRole('button', { name: '2단계 인증 설정 시작' }))

    // then: 등록 정보(비밀키와 인증 앱 주소)가 보인다
    expect(await screen.findByText('JBSWY3DPEHPK3PXP')).toBeInTheDocument()
    expect(screen.getByRole('link', { name: '인증 앱에서 열기' })).toHaveAttribute('href', SETUP_RES.otpauthUri)

    // when: 코드 입력
    await user.type(screen.getByLabelText('인증 코드'), '123456')
    await user.click(screen.getByRole('button', { name: '확인' }))

    // then: 복구 코드가 보이고, 저장했어요를 누르기 전에는 닫히지 않는다
    expect(await screen.findByText('aaaa-1111')).toBeInTheDocument()
    expect(screen.getByText('bbbb-2222')).toBeInTheDocument()
    expect(enableBody).toEqual({ code: '123456' })
    expect(onEnabled).not.toHaveBeenCalled()

    // when
    await user.click(screen.getByRole('button', { name: '저장했어요' }))

    // then: 복구 코드는 화면에서 사라지고 완료가 알려진다
    expect(onEnabled).toHaveBeenCalledTimes(1)
    expect(screen.queryByText('aaaa-1111')).not.toBeInTheDocument()
  })

  it('FE1-19: 틀린 코드(TWO_FACTOR_CODE_MISMATCH)는 오류 문구를 보이고 코드 칸을 비워 다시 입력받는다', async () => {
    // 근거: 이슈 #56 FE1-19, 정책 7.3
    // given
    server.use(
      csrfHandler,
      http.post(SETUP, () => HttpResponse.json(SETUP_RES)),
      http.post(ENABLE, () => problem(400, 'TWO_FACTOR_CODE_MISMATCH', '코드 불일치')),
    )
    const onEnabled = vi.fn()
    const user = userEvent.setup()
    renderWithQuery(<TwoFactorSetup onEnabled={onEnabled} />)
    await user.click(screen.getByRole('button', { name: '2단계 인증 설정 시작' }))
    await user.type(await screen.findByLabelText('인증 코드'), '000000')

    // when
    await user.click(screen.getByRole('button', { name: '확인' }))

    // then
    expect(await screen.findByRole('alert')).toHaveTextContent('인증 앱의 코드가 올바르지 않습니다.')
    expect(screen.getByLabelText('인증 코드')).toHaveValue('')
    expect(onEnabled).not.toHaveBeenCalled()
  })

  it('FE1-19: 이미 켜져 있으면(409) 안내를 보여 준다', async () => {
    // 근거: 이슈 #56 FE1-19, 정책 7.3
    // given
    server.use(csrfHandler, http.post(SETUP, () => problem(409, 'TWO_FACTOR_ALREADY_ENABLED', '이미 켜짐')))
    const user = userEvent.setup()
    renderWithQuery(<TwoFactorSetup onEnabled={vi.fn()} />)

    // when
    await user.click(screen.getByRole('button', { name: '2단계 인증 설정 시작' }))

    // then
    expect(await screen.findByRole('alert')).toHaveTextContent('2단계 인증이 이미 켜져 있습니다.')
  })
})
