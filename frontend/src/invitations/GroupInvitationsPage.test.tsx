import { screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { http, HttpResponse } from 'msw'
import { describe, expect, it } from 'vitest'
import { routes } from '../app/routes'
import { problem } from '../test/api'
import {
  GROUP_INVITATION_URL,
  GROUP_INVITATIONS_URL,
  GROUP_URL,
  groupDetail,
  mockSignedIn,
  sentInvitation,
  type SentInvitation,
} from '../test/groupsApi'
import { renderRoutes } from '../test/render'
import { server } from '../test/server'

function mockGroup(pending: SentInvitation[]) {
  mockSignedIn()
  server.use(
    http.get(GROUP_URL, () => HttpResponse.json(groupDetail())),
    http.get(GROUP_INVITATIONS_URL, () => HttpResponse.json(pending)),
  )
}

describe('보낸 초대 화면', () => {
  it('FE3-08: OWNER가 이메일로 초대하면 201 뒤 대기 목록에 나타난다', async () => {
    // 근거: 이슈 #58 FE3-08, 정책 2.4
    // given
    mockSignedIn()
    let pending: SentInvitation[] = []
    let body: unknown
    server.use(
      http.get(GROUP_URL, () => HttpResponse.json(groupDetail())),
      http.get(GROUP_INVITATIONS_URL, () => HttpResponse.json(pending)),
      http.post(GROUP_INVITATIONS_URL, async ({ request }) => {
        body = await request.json()
        pending = [sentInvitation(5, 'new@example.com')]
        return HttpResponse.json(pending[0], { status: 201 })
      }),
    )
    const user = userEvent.setup()
    renderRoutes(routes, '/groups/1/invitations')

    // when
    await user.type(await screen.findByLabelText('초대할 이메일'), 'new@example.com')
    await user.click(screen.getByRole('button', { name: '초대하기' }))

    // then
    const list = await screen.findByRole('list', { name: '대기 중인 초대' })
    expect(within(list).getByText('new@example.com')).toBeInTheDocument()
    expect(body).toEqual({ email: 'new@example.com' })
    expect(screen.getByLabelText('초대할 이메일')).toHaveValue('')
  })

  it.each([
    ['ALREADY_GROUP_MEMBER', '이미 그룹 멤버입니다.'],
    ['CONFLICT', '다른 변경과 겹쳐 처리하지 못했습니다.'],
  ])('FE3-09: 409 %s이면 오류 메시지를 보이고 목록은 그대로다', async (code, message) => {
    // 근거: 이슈 #58 FE3-09 (이미 멤버 = ALREADY_GROUP_MEMBER, 이미 초대한 이메일은 일반 CONFLICT로 매핑)
    // given
    mockGroup([sentInvitation(1, 'old@example.com')])
    server.use(http.post(GROUP_INVITATIONS_URL, () => problem(409, code, '충돌')))
    const user = userEvent.setup()
    renderRoutes(routes, '/groups/1/invitations')

    // when
    await user.type(await screen.findByLabelText('초대할 이메일'), 'dup@example.com')
    await user.click(screen.getByRole('button', { name: '초대하기' }))

    // then
    expect(await screen.findByRole('alert')).toHaveTextContent(message)
    const list = screen.getByRole('list', { name: '대기 중인 초대' })
    expect(within(list).getAllByRole('listitem')).toHaveLength(1)
  })

  it('FE3-X8: 이메일 형식이 틀려 400이면 이메일 칸에 필드 오류를 보인다', async () => {
    // 근거: openapi InvitationCreateReq(format email), 명세에 없는 입력 오류 경로를 더함
    // given
    mockGroup([])
    server.use(
      http.post(GROUP_INVITATIONS_URL, () =>
        problem(400, 'INVALID_INPUT', '입력값 오류', { errors: [{ field: 'email', message: '올바른 이메일 형식이 아닙니다.' }] }),
      ),
    )
    const user = userEvent.setup()
    renderRoutes(routes, '/groups/1/invitations')

    // when
    await user.type(await screen.findByLabelText('초대할 이메일'), 'not-an-email')
    await user.click(screen.getByRole('button', { name: '초대하기' }))

    // then
    expect(await screen.findByText('올바른 이메일 형식이 아닙니다.')).toBeInTheDocument()
    expect(screen.getByLabelText('초대할 이메일')).toBeInvalid()
  })

  it('FE3-10: 대기 중인 초대를 취소하면 목록에서 사라진다', async () => {
    // 근거: 이슈 #58 FE3-10
    // given
    mockSignedIn()
    let pending = [sentInvitation(1, 'a@example.com'), sentInvitation(2, 'b@example.com')]
    let deleted: string | undefined
    server.use(
      http.get(GROUP_URL, () => HttpResponse.json(groupDetail())),
      http.get(GROUP_INVITATIONS_URL, () => HttpResponse.json(pending)),
      http.delete(GROUP_INVITATION_URL, ({ params }) => {
        deleted = String(params.invitationId)
        pending = pending.filter((item) => String(item.id) !== deleted)
        return new HttpResponse(null, { status: 204 })
      }),
    )
    const user = userEvent.setup()
    renderRoutes(routes, '/groups/1/invitations')

    // when
    await user.click(await screen.findByRole('button', { name: 'a@example.com 초대 취소' }))

    // then
    const list = await screen.findByRole('list', { name: '대기 중인 초대' })
    await within(list).findByText('b@example.com')
    expect(within(list).queryByText('a@example.com')).not.toBeInTheDocument()
    expect(deleted).toBe('1')
  })

  it('FE3-10: 이미 처리된 초대라 409이면 안내하고 목록을 새로 불러온다', async () => {
    // 근거: 이슈 #58 FE3-10 ("409면 새로고침")
    // given
    mockSignedIn()
    let pending = [sentInvitation(1, 'a@example.com')]
    server.use(
      http.get(GROUP_URL, () => HttpResponse.json(groupDetail())),
      http.get(GROUP_INVITATIONS_URL, () => HttpResponse.json(pending)),
      http.delete(GROUP_INVITATION_URL, () => {
        pending = [] // 그 사이 상대가 수락했다
        return problem(409, 'INVITATION_NOT_PENDING', '이미 처리됨')
      }),
    )
    const user = userEvent.setup()
    renderRoutes(routes, '/groups/1/invitations')

    // when
    await user.click(await screen.findByRole('button', { name: 'a@example.com 초대 취소' }))

    // then
    expect(await screen.findByRole('alert')).toHaveTextContent('이미 처리되었거나 취소된 초대입니다.')
    expect(await screen.findByText('대기 중인 초대가 없어요')).toBeInTheDocument()
    expect(screen.queryByText('a@example.com')).not.toBeInTheDocument()
  })

  it('FE3-X9: 대기 초대가 없으면 빈 상태 문구를 보인다', async () => {
    // 근거: 명세에 없는 빈 목록 경계를 더함
    // given
    mockGroup([])

    // when
    renderRoutes(routes, '/groups/1/invitations')

    // then
    expect(await screen.findByText('대기 중인 초대가 없어요')).toBeInTheDocument()
  })

  it('FE3-X10: 일반 멤버가 들어오면 초대 폼 없이 OWNER 전용 안내를 보인다', async () => {
    // 근거: 이슈 #58 화면 설계 "OWNER만 초대" (서버도 403으로 막는다)
    // given
    mockSignedIn()
    server.use(http.get(GROUP_URL, () => HttpResponse.json(groupDetail({ owner: { id: 2, name: '김인계' } }))))

    // when
    renderRoutes(routes, '/groups/1/invitations')

    // then
    expect(await screen.findByText('초대는 OWNER만 보낼 수 있어요.')).toBeInTheDocument()
    expect(screen.queryByLabelText('초대할 이메일')).not.toBeInTheDocument()
  })
})
