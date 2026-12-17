import { screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { http, HttpResponse } from 'msw'
import { describe, expect, it } from 'vitest'
import { routes } from '../app/routes'
import { problem } from '../test/api'
import {
  ACCEPT_URL,
  DECLINE_URL,
  GROUPS_URL,
  MY_INVITATIONS_URL,
  mockSignedIn,
  receivedInvitation,
  type ReceivedInvitation,
} from '../test/groupsApi'
import { renderRoutes } from '../test/render'
import { server } from '../test/server'

function mockReceived(initial: ReceivedInvitation[]) {
  mockSignedIn()
  let items = initial
  server.use(
    http.get(MY_INVITATIONS_URL, () => HttpResponse.json(items)),
    http.get(GROUPS_URL, () => HttpResponse.json({ items: [], nextCursor: null })),
  )
  return {
    remove(id: number) {
      items = items.filter((item) => item.id !== id)
    },
  }
}

describe('받은 초대 화면', () => {
  it('FE3-11: 초대를 수락하면 그룹 목록으로 이동한다', async () => {
    // 근거: 이슈 #58 FE3-11, 정책 2.4
    // given
    const state = mockReceived([receivedInvitation(1, '재무팀'), receivedInvitation(2, '독서 동아리')])
    let accepted: string | undefined
    server.use(
      http.post(ACCEPT_URL, ({ params }) => {
        accepted = String(params.invitationId)
        state.remove(1)
        return HttpResponse.json({ id: 11, name: '재무팀' })
      }),
    )
    const user = userEvent.setup()
    const { router } = renderRoutes(routes, '/invitations')

    // when
    await user.click(await screen.findByRole('button', { name: '재무팀 초대 수락' }))

    // then
    expect(await screen.findByRole('heading', { name: '그룹' })).toBeInTheDocument()
    expect(router.state.location.pathname).toBe('/groups')
    expect(accepted).toBe('1')
  })

  it('FE3-12: 초대를 거절하면 목록에서 사라지고 화면에 남는다', async () => {
    // 근거: 이슈 #58 FE3-12
    // given
    const state = mockReceived([receivedInvitation(1, '재무팀'), receivedInvitation(2, '독서 동아리')])
    server.use(
      http.post(DECLINE_URL, () => {
        state.remove(2)
        return new HttpResponse(null, { status: 204 })
      }),
    )
    const user = userEvent.setup()
    const { router } = renderRoutes(routes, '/invitations')

    // when
    await user.click(await screen.findByRole('button', { name: '독서 동아리 초대 거절' }))

    // then
    const list = await screen.findByRole('list', { name: '받은 초대' })
    await within(list).findByText(/재무팀/)
    expect(within(list).queryByText(/독서 동아리/)).not.toBeInTheDocument()
    expect(router.state.location.pathname).toBe('/invitations')
  })

  it('FE3-13: 수락이 409 INVITATION_NOT_PENDING이면 취소·만료 안내를 보이고 목록을 새로 불러온다', async () => {
    // 근거: 이슈 #58 FE3-13
    // given
    const state = mockReceived([receivedInvitation(1, '재무팀'), receivedInvitation(2, '독서 동아리')])
    server.use(
      http.post(ACCEPT_URL, () => {
        state.remove(1) // 그 사이 초대가 취소됐다
        return problem(409, 'INVITATION_NOT_PENDING', '이미 처리됨')
      }),
    )
    const user = userEvent.setup()
    const { router } = renderRoutes(routes, '/invitations')

    // when
    await user.click(await screen.findByRole('button', { name: '재무팀 초대 수락' }))

    // then
    expect(await screen.findByRole('alert')).toHaveTextContent('이미 처리되었거나 취소된 초대입니다.')
    const list = await screen.findByRole('list', { name: '받은 초대' })
    expect(within(list).queryByText(/재무팀/)).not.toBeInTheDocument()
    expect(within(list).getByText(/독서 동아리/)).toBeInTheDocument()
    expect(router.state.location.pathname).toBe('/invitations')
  })

  it('FE3-X11: 이미 멤버인 그룹의 초대를 수락하면(409 ALREADY_GROUP_MEMBER) 안내만 보이고 이동하지 않는다', async () => {
    // 근거: openapi POST /invitations/{id}/accept 409 ALREADY_GROUP_MEMBER, 명세에 없는 실패 경로를 더함
    // given
    mockReceived([receivedInvitation(1, '재무팀')])
    server.use(http.post(ACCEPT_URL, () => problem(409, 'ALREADY_GROUP_MEMBER', '이미 멤버')))
    const user = userEvent.setup()
    const { router } = renderRoutes(routes, '/invitations')

    // when
    await user.click(await screen.findByRole('button', { name: '재무팀 초대 수락' }))

    // then
    expect(await screen.findByRole('alert')).toHaveTextContent('이미 그룹 멤버입니다.')
    expect(router.state.location.pathname).toBe('/invitations')
  })

  it('FE3-X12: 받은 초대가 없으면 빈 상태 문구를 보인다', async () => {
    // 근거: 명세에 없는 빈 목록 경계를 더함
    // given
    mockReceived([])

    // when
    renderRoutes(routes, '/invitations')

    // then
    expect(await screen.findByText('받은 초대가 없어요')).toBeInTheDocument()
  })

  it('FE3-X13: 초대마다 그룹 이름과 초대한 사람, 만료 시각(KST)을 보여 준다', async () => {
    // 근거: openapi InvitationReceivedRes. 수락 여부를 한눈에 판단할 정보를 보인다
    // given
    mockReceived([receivedInvitation(1, '재무팀', '김인계')])

    // when
    renderRoutes(routes, '/invitations')

    // then
    const item = within(await screen.findByRole('list', { name: '받은 초대' })).getByRole('listitem')
    expect(item).toHaveTextContent('재무팀')
    expect(item).toHaveTextContent('김인계')
    expect(item).toHaveTextContent('2026-12-24 14:00')
  })
})
