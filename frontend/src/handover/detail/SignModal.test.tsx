import { screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { http, HttpResponse } from 'msw'
import { describe, expect, it } from 'vitest'
import { routes } from '../../app/routes'
import { mockSignedIn } from '../../test/groupsApi'
import { HANDOVER_ID, RECEIVER, SIGN_URL, handoverDetail, mockHandoverDetail, problem } from '../../test/handoverApi'
import { renderRoutes } from '../../test/render'
import { server } from '../../test/server'

const PATH = `/handovers/${HANDOVER_ID}`

async function openSignModal(user: ReturnType<typeof userEvent.setup>) {
  await user.click(await screen.findByRole('button', { name: '서명하기' }))
  return await screen.findByRole('dialog')
}

describe('서명 재확인 창', () => {
  it('FE7-07: 재확인을 입력해 제출하면 POST한 뒤 단계가 다음으로 갱신된다', async () => {
    // 근거: 정책 5.3, 7.5, 이슈 #62 FE7-07
    // given
    mockSignedIn()
    const state = mockHandoverDetail()
    let body: unknown
    server.use(
      http.post(SIGN_URL, async ({ request }) => {
        body = await request.json()
        state.detail = handoverDetail({
          status: 'RECEIVER_TURN',
          currentSigner: RECEIVER,
          signatures: [{ step: 'ASSIGNOR', signer: { id: 1, name: '조상근', withdrawn: false }, signedAt: '2026-12-11T01:00:00Z' }],
        })
        return HttpResponse.json(state.detail)
      }),
    )
    const user = userEvent.setup()
    renderRoutes(routes, PATH)

    // when
    const dialog = await openSignModal(user)
    await user.type(within(dialog).getByLabelText('비밀번호'), 'pw-1234')
    await user.click(within(dialog).getByRole('button', { name: '서명' }))

    // then
    const steps = await screen.findByRole('list', { name: '진행 단계' })
    await within(steps).findByText('인수자')
    expect(within(steps).getByText('인수자').closest('li')).toHaveAttribute('aria-current', 'step')
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument()
    expect(screen.queryByRole('button', { name: '서명하기' })).not.toBeInTheDocument()
    expect(body).toEqual({ reauth: { password: 'pw-1234' } })
  })

  it('FE7-07: 2단계 인증을 켠 사용자는 인증 코드로 재확인한다', async () => {
    // 근거: 정책 7.5 제2항, 이슈 #62 FE7-07
    // given
    mockSignedIn({ twoFactorEnabled: true })
    mockHandoverDetail()
    let body: unknown
    server.use(
      http.post(SIGN_URL, async ({ request }) => {
        body = await request.json()
        return HttpResponse.json(handoverDetail({ status: 'RECEIVER_TURN', currentSigner: RECEIVER }))
      }),
    )
    const user = userEvent.setup()
    renderRoutes(routes, PATH)

    // when
    const dialog = await openSignModal(user)
    await user.type(within(dialog).getByLabelText('인증 코드'), '123456')
    await user.click(within(dialog).getByRole('button', { name: '서명' }))

    // then
    await screen.findByRole('button', { name: '문서 보기' })
    expect(body).toEqual({ reauth: { code: '123456' } })
  })

  it('FE7-08: 재확인이 틀리면 창 안에 REAUTH_FAILED 문구를 보이고 창은 열려 있다', async () => {
    // 근거: 정책 7.5, 이슈 #62 FE7-08
    // given
    mockSignedIn()
    mockHandoverDetail()
    server.use(http.post(SIGN_URL, () => problem(401, 'REAUTH_FAILED', '본인 확인 실패')))
    const user = userEvent.setup()
    renderRoutes(routes, PATH)

    // when
    const dialog = await openSignModal(user)
    await user.type(within(dialog).getByLabelText('비밀번호'), 'wrong')
    await user.click(within(dialog).getByRole('button', { name: '서명' }))

    // then
    expect(await within(dialog).findByText('본인 확인에 실패했습니다. 비밀번호나 인증 코드를 다시 확인해 주세요.')).toBeInTheDocument()
    expect(screen.getByRole('dialog')).toBeInTheDocument()
  })

  it('FE7-08: 잠긴 계정(423)이면 잠금 안내와 해제 시각을 보인다', async () => {
    // 근거: 정책 7.5, 이슈 #62 FE7-08
    // given
    mockSignedIn()
    mockHandoverDetail()
    server.use(http.post(SIGN_URL, () => problem(423, 'ACCOUNT_LOCKED', '잠김', { unlockAt: '2026-12-18T01:30:00Z' })))
    const user = userEvent.setup()
    renderRoutes(routes, PATH)

    // when
    const dialog = await openSignModal(user)
    await user.type(within(dialog).getByLabelText('비밀번호'), 'wrong')
    await user.click(within(dialog).getByRole('button', { name: '서명' }))

    // then
    expect(await within(dialog).findByText(/로그인에 여러 번 실패해 계정이 잠겼습니다/)).toHaveTextContent('잠금 해제: 2026-12-18 10:30')
  })

  it('FE7-09: 409 HANDOVER_NOT_YOUR_TURN이면 상태를 다시 받아 안내한다', async () => {
    // 근거: 정책 5.3, 이슈 #62 FE7-09
    // given: 서명하는 사이 다른 곳에서 이미 서명되어 인수자 차례가 된 상황
    mockSignedIn()
    const state = mockHandoverDetail()
    server.use(
      http.post(SIGN_URL, () => {
        state.detail = handoverDetail({ status: 'RECEIVER_TURN', currentSigner: RECEIVER })
        return problem(409, 'HANDOVER_NOT_YOUR_TURN', '차례가 아님')
      }),
    )
    const user = userEvent.setup()
    renderRoutes(routes, PATH)
    const dialog = await openSignModal(user)
    const before = state.gets

    // when
    await user.type(within(dialog).getByLabelText('비밀번호'), 'pw-1234')
    await user.click(within(dialog).getByRole('button', { name: '서명' }))

    // then
    expect(await screen.findByText('지금은 서명할 차례가 아닙니다. 앞 단계의 서명이 끝나면 다시 시도해 주세요.')).toBeInTheDocument()
    expect(state.gets).toBeGreaterThan(before)
    expect(screen.queryByRole('button', { name: '서명하기' })).not.toBeInTheDocument()
  })
})
