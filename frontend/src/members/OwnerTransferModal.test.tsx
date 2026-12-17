import { screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { http, HttpResponse } from 'msw'
import { describe, expect, it } from 'vitest'
import { routes } from '../app/routes'
import { problem } from '../test/api'
import { GROUP_URL, GROUPS_URL, MEMBERS, MEMBERS_URL, TRANSFER_URL, groupDetail, mockSignedIn } from '../test/groupsApi'
import { renderRoutes } from '../test/render'
import { server } from '../test/server'

/** 양도가 성공하면 서버의 OWNER가 바뀐 것처럼 응답한다. */
function setup(overrides: Parameters<typeof mockSignedIn>[0] = {}) {
  mockSignedIn(overrides)
  let ownerId = 1
  const state = { body: undefined as unknown }
  server.use(
    http.get(GROUP_URL, () =>
      HttpResponse.json(groupDetail({ owner: { id: ownerId, name: MEMBERS.find((m) => m.userId === ownerId)?.name ?? '' } })),
    ),
    http.get(MEMBERS_URL, () => HttpResponse.json(MEMBERS.map((m) => ({ ...m, owner: m.userId === ownerId })))),
    http.get(GROUPS_URL, () => HttpResponse.json({ items: [], nextCursor: null })),
    http.post(TRANSFER_URL, async ({ request }) => {
      state.body = await request.json()
      ownerId = (state.body as { userId: number }).userId
      return HttpResponse.json({ id: 1, name: '재무팀' })
    }),
  )
  return state
}

async function openTransfer() {
  const user = userEvent.setup()
  await user.click(await screen.findByRole('button', { name: '김인계에게 양도' }))
  const dialog = await screen.findByRole('dialog', { name: 'OWNER 양도' })
  return { user, dialog }
}

describe('OWNER 양도 모달', () => {
  it('FE3-19: 재확인을 입력해 양도하면 내 역할이 일반 멤버로 바뀌고 OWNER 전용 버튼이 사라진다', async () => {
    // 근거: 이슈 #58 FE3-19, 정책 2.3 (양도는 본인 재확인 필요)
    // given
    const state = setup()
    renderRoutes(routes, '/groups/1/members')
    const { user, dialog } = await openTransfer()
    expect(dialog).toHaveTextContent('김인계')

    // when
    await user.type(within(dialog).getByLabelText('비밀번호'), 'password123')
    await user.click(within(dialog).getByRole('button', { name: '양도 확정' }))

    // then: 모달이 닫히고, 나는 더 이상 OWNER 기능을 쓰지 못한다
    expect(await screen.findByText('내 역할: 멤버')).toBeInTheDocument()
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument()
    expect(screen.queryByRole('button', { name: /제거$/ })).not.toBeInTheDocument()
    expect(screen.queryByRole('button', { name: /양도$/ })).not.toBeInTheDocument()
    expect(state.body).toEqual({ userId: 2, reauth: { password: 'password123' } })
  })

  it('FE3-20: 재확인이 틀리면(400 REAUTH_FAILED) 창 안에 본인 확인 실패 문구를 보이고 양도하지 않는다', async () => {
    // 근거: 이슈 #58 FE3-20
    // given
    setup()
    server.use(http.post(TRANSFER_URL, () => problem(400, 'REAUTH_FAILED', '재확인 실패')))
    renderRoutes(routes, '/groups/1/members')
    const { user, dialog } = await openTransfer()

    // when
    await user.type(within(dialog).getByLabelText('비밀번호'), 'wrong')
    await user.click(within(dialog).getByRole('button', { name: '양도 확정' }))

    // then
    expect(await within(dialog).findByRole('alert')).toHaveTextContent('본인 확인에 실패했습니다.')
    expect(screen.getByRole('button', { name: '김인계에게 양도' })).toBeInTheDocument()
  })

  it('FE3-20: 계정이 잠겨 423이면 잠금 해제 시각을 안내한다', async () => {
    // 근거: 이슈 #58 FE3-20 ("423 → 잠금 안내"), 정책 7.5
    // given
    setup()
    server.use(
      http.post(TRANSFER_URL, () => problem(423, 'ACCOUNT_LOCKED', '계정 잠김', { unlockAt: '2026-12-17T06:30:00Z' })),
    )
    renderRoutes(routes, '/groups/1/members')
    const { user, dialog } = await openTransfer()

    // when
    await user.type(within(dialog).getByLabelText('비밀번호'), 'wrong')
    await user.click(within(dialog).getByRole('button', { name: '양도 확정' }))

    // then
    const alert = await within(dialog).findByRole('alert')
    expect(alert).toHaveTextContent('계정이 잠겼습니다')
    expect(alert).toHaveTextContent('잠금 해제: 2026-12-17 15:30')
  })

  it('FE3-X16: 2단계 인증을 켠 OWNER는 인증 코드로 재확인해 양도한다', async () => {
    // 근거: 정책 7.5 제2항
    // given
    const state = setup({ twoFactorEnabled: true })
    renderRoutes(routes, '/groups/1/members')
    const { user, dialog } = await openTransfer()

    // when
    expect(within(dialog).queryByLabelText('비밀번호')).not.toBeInTheDocument()
    await user.type(within(dialog).getByLabelText('인증 코드'), '123456')
    await user.click(within(dialog).getByRole('button', { name: '양도 확정' }))

    // then
    expect(await screen.findByText('내 역할: 멤버')).toBeInTheDocument()
    expect(state.body).toEqual({ userId: 2, reauth: { code: '123456' } })
  })

  it('FE3-X17: 양도할 멤버가 그룹에서 빠졌으면(400 NOT_GROUP_MEMBER) 안내를 보인다', async () => {
    // 근거: openapi POST /groups/{id}/owner-transfer 400 NOT_GROUP_MEMBER, 명세에 없는 실패 경로를 더함
    // given
    setup()
    server.use(http.post(TRANSFER_URL, () => problem(400, 'NOT_GROUP_MEMBER', '멤버 아님')))
    renderRoutes(routes, '/groups/1/members')
    const { user, dialog } = await openTransfer()

    // when
    await user.type(within(dialog).getByLabelText('비밀번호'), 'password123')
    await user.click(within(dialog).getByRole('button', { name: '양도 확정' }))

    // then
    expect(await within(dialog).findByRole('alert')).toHaveTextContent('그룹 멤버만 지정할 수 있습니다.')
  })
})
