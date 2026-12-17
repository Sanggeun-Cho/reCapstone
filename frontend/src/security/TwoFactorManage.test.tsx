import { screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { http, HttpResponse } from 'msw'
import { describe, expect, it, vi } from 'vitest'
import { csrfHandler, problem } from '../test/api'
import { renderWithQuery } from '../test/render'
import { server } from '../test/server'
import { TwoFactorManage } from './TwoFactorManage'

const DISABLE = '*/api/v1/users/me/2fa/disable'
const RECOVERY = '*/api/v1/users/me/2fa/recovery-codes'

function disableGroup() {
  return within(screen.getByRole('group', { name: '2단계 인증 끄기' }))
}
function recoveryGroup() {
  return within(screen.getByRole('group', { name: '복구 코드 다시 만들기' }))
}

async function submitDisable() {
  const user = userEvent.setup()
  await user.type(disableGroup().getByLabelText('비밀번호'), 'password123')
  await user.type(disableGroup().getByLabelText('인증 코드'), '123456')
  await user.click(disableGroup().getByRole('button', { name: '2단계 인증 끄기' }))
}

describe('2단계 인증 관리', () => {
  it('FE1-20: 비밀번호와 코드로 끄면 DISABLE을 호출하고 완료를 알린다', async () => {
    // 근거: 이슈 #56 FE1-20, 정책 7.3, 7.5
    // given
    let body: unknown
    server.use(
      csrfHandler,
      http.post(DISABLE, async ({ request }) => {
        body = await request.json()
        return new HttpResponse(null, { status: 204 })
      }),
    )
    const onChanged = vi.fn()
    renderWithQuery(<TwoFactorManage onChanged={onChanged} />)

    // when
    await submitDisable()

    // then
    await vi.waitFor(() => expect(onChanged).toHaveBeenCalledTimes(1))
    expect(body).toEqual({ password: 'password123', code: '123456' })
  })

  it('FE1-20: 비밀번호나 코드가 틀리면(REAUTH_FAILED) 오류를 보이고 상태를 바꾸지 않는다', async () => {
    // 근거: 이슈 #56 FE1-20 "틀리면 오류"
    // given
    server.use(csrfHandler, http.post(DISABLE, () => problem(401, 'REAUTH_FAILED', '재확인 실패')))
    const onChanged = vi.fn()
    renderWithQuery(<TwoFactorManage onChanged={onChanged} />)

    // when
    await submitDisable()

    // then
    expect(await disableGroup().findByRole('alert')).toHaveTextContent('본인 확인에 실패했습니다.')
    expect(onChanged).not.toHaveBeenCalled()
  })

  it('FE1-20: 423이면 잠금 안내와 해제 시각을 보여 준다', async () => {
    // 근거: 이슈 #56 FE1-20 "423이면 잠금 안내", 정책 7.2
    // given
    server.use(
      csrfHandler,
      http.post(DISABLE, () => problem(423, 'ACCOUNT_LOCKED', '잠김', { unlockAt: '2999-12-17T05:30:00Z' })),
    )
    renderWithQuery(<TwoFactorManage onChanged={vi.fn()} />)

    // when
    await submitDisable()

    // then
    expect(await disableGroup().findByRole('alert')).toHaveTextContent(/잠금 해제.*14:30/)
  })

  it('FE1-20: 복구 코드를 다시 만들면 새 복구 코드를 보여 준다', async () => {
    // 근거: 이슈 #56 FE1-20, 정책 7.3 (이전 복구 코드는 쓸 수 없게 된다)
    // given
    let body: unknown
    server.use(
      csrfHandler,
      http.post(RECOVERY, async ({ request }) => {
        body = await request.json()
        return HttpResponse.json({ recoveryCodes: ['new1-aaaa', 'new2-bbbb'] })
      }),
    )
    const user = userEvent.setup()
    renderWithQuery(<TwoFactorManage onChanged={vi.fn()} />)

    // when
    await user.type(recoveryGroup().getByLabelText('인증 코드'), '654321')
    await user.click(recoveryGroup().getByRole('button', { name: '복구 코드 다시 만들기' }))

    // then
    expect(await screen.findByText('new1-aaaa')).toBeInTheDocument()
    expect(screen.getByText('new2-bbbb')).toBeInTheDocument()
    expect(body).toEqual({ code: '654321' })
  })

  it('FE1-20: 운영자는 2단계 인증을 끌 수 없어 끄기 영역이 보이지 않는다', async () => {
    // 근거: 이슈 #56 FE1-20, 정책 10.2 (운영자는 2단계 인증을 끌 수 없다. 명세에 없는 경계를 더함)
    // given / when
    renderWithQuery(<TwoFactorManage canDisable={false} onChanged={vi.fn()} />)

    // then
    expect(screen.queryByRole('group', { name: '2단계 인증 끄기' })).not.toBeInTheDocument()
    expect(screen.getByRole('group', { name: '복구 코드 다시 만들기' })).toBeInTheDocument()
  })
})
