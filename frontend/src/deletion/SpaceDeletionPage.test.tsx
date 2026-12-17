import { screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { http, HttpResponse } from 'msw'
import { describe, expect, it } from 'vitest'
import { routes } from '../app/routes'
import { problem } from '../test/api'
import { renderRoutes } from '../test/render'
import { server } from '../test/server'
import { APPROVE_URL, DELETION_REQUEST_URL, REJECT_URL, SPACE_ID, SPACES_URL, mockSpace } from '../test/spacesApi'

const PATH = `/spaces/${SPACE_ID}/deletion`

type Request = { requestedBy: { id: number; name: string }; requestedAt: string; expiresAt: string }
type Pending = Request | null

function pending(requesterId: number): Request {
  return {
    requestedBy: { id: requesterId, name: requesterId === 1 ? '조상근' : '김인계' },
    requestedAt: '2026-12-10T01:00:00Z',
    expiresAt: '2026-12-17T01:00:00Z',
  }
}

/** 대기 요청 조회: 없으면 404(백엔드는 대기 요청이 없을 때 NOT_FOUND). */
function mockPending(initial: Pending) {
  const state = { pending: initial }
  server.use(
    http.get(DELETION_REQUEST_URL, () => (state.pending ? HttpResponse.json(state.pending) : problem(404, 'NOT_FOUND', '없음'))),
  )
  return state
}

describe('스페이스 삭제 요청 화면', () => {
  it('FE4-21: 담당자가 본인 확인 뒤 삭제를 요청하면 승인 대기 상태를 보여 준다', async () => {
    // 근거: 정책 3.4, 7.5, 이슈 #59 FE4-21
    // given: 담당자(나, id 1)와 OWNER(id 9)
    mockSpace({ role: 'ASSIGNEE' })
    const state = mockPending(null)
    let posted: unknown
    server.use(
      http.post(DELETION_REQUEST_URL, async ({ request }) => {
        posted = await request.json()
        state.pending = pending(1)
        return HttpResponse.json({ deleted: false, request: state.pending })
      }),
    )
    const user = userEvent.setup()
    renderRoutes(routes, PATH)

    // when
    await user.click(await screen.findByRole('button', { name: '삭제 요청' }))
    const dialog = await screen.findByRole('dialog', { name: '스페이스 삭제 요청' })
    await user.type(within(dialog).getByLabelText('비밀번호'), 'pw-1234!')
    await user.click(within(dialog).getByRole('button', { name: '삭제 요청' }))

    // then
    expect(await screen.findByText(/승인을 기다리고 있어요/)).toBeInTheDocument()
    expect(posted).toEqual({ reauth: { password: 'pw-1234!' } })
    expect(screen.getByRole('button', { name: '요청 철회' })).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: '삭제 요청' })).not.toBeInTheDocument()
  })

  it('FE4-21: 상대가 없어 바로 삭제되면(deleted: true) 목록 화면으로 이동한다', async () => {
    // 근거: 정책 3.4(동의할 상대가 없으면 즉시 삭제), 이슈 #59 FE4-21
    // given: 내가 OWNER이면서 담당자가 비어 있다
    mockSpace({ role: 'OWNER', vacant: true })
    mockPending(null)
    server.use(
      http.post(DELETION_REQUEST_URL, () => HttpResponse.json({ deleted: true })),
      http.get(SPACES_URL, () => HttpResponse.json({ content: [], page: 1, size: 20, totalElements: 0, totalPages: 1 })),
    )
    const user = userEvent.setup()
    const { router } = renderRoutes(routes, PATH)

    // when
    await user.click(await screen.findByRole('button', { name: '삭제 요청' }))
    const dialog = await screen.findByRole('dialog', { name: '스페이스 삭제 요청' })
    await user.type(within(dialog).getByLabelText('비밀번호'), 'pw-1234!')
    await user.click(within(dialog).getByRole('button', { name: '삭제 요청' }))

    // then
    await screen.findByRole('button', { name: '스페이스 만들기' })
    expect(router.state.location.pathname).toBe('/groups/1/spaces')
  })

  it('FE4-22: 요청한 본인에게는 승인·거절 버튼을 보이지 않는다', async () => {
    // 근거: 정책 3.4(요청하지 않은 쪽이 승인), 이슈 #59 FE4-22
    // given: 내(id 1)가 요청자
    mockSpace({ role: 'ASSIGNEE' })
    mockPending(pending(1))

    // when
    renderRoutes(routes, PATH)

    // then
    expect(await screen.findByText(/승인을 기다리고 있어요/)).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: '승인' })).not.toBeInTheDocument()
    expect(screen.queryByRole('button', { name: '거절' })).not.toBeInTheDocument()
  })

  it('FE4-22: 서버가 본인 승인을 막으면(409) SELF_APPROVAL_NOT_ALLOWED 문구를 보여 준다', async () => {
    // 근거: 정책 3.4, 이슈 #59 FE4-22
    // given: 화면은 상대 요청으로 보였지만 서버는 본인 요청으로 판단한 상황
    mockSpace({ role: 'OWNER' })
    mockPending(pending(2))
    server.use(http.post(APPROVE_URL, () => problem(409, 'SELF_APPROVAL_NOT_ALLOWED', '본인 승인')))
    const user = userEvent.setup()
    renderRoutes(routes, PATH)

    // when
    await user.click(await screen.findByRole('button', { name: '승인' }))
    const dialog = await screen.findByRole('dialog', { name: '삭제 승인' })
    await user.type(within(dialog).getByLabelText('비밀번호'), 'pw-1234!')
    await user.click(within(dialog).getByRole('button', { name: '승인' }))

    // then
    expect(await within(dialog).findByText('요청한 사람은 스스로 승인하거나 거절할 수 없습니다.')).toBeInTheDocument()
  })

  it('FE4-23: 상대 역할 사용자가 승인하면 삭제되고 스페이스 목록으로 간다', async () => {
    // 근거: 정책 3.4, 7.5, 이슈 #59 FE4-23
    // given: 담당자(id 2)가 요청, 내(OWNER, id 1)가 승인
    mockSpace({ role: 'OWNER' })
    mockPending(pending(2))
    let approved: unknown
    server.use(
      http.post(APPROVE_URL, async ({ request }) => {
        approved = await request.json()
        return new HttpResponse(null, { status: 204 })
      }),
      http.get(SPACES_URL, () => HttpResponse.json({ content: [], page: 1, size: 20, totalElements: 0, totalPages: 1 })),
    )
    const user = userEvent.setup()
    const { router } = renderRoutes(routes, PATH)

    // when
    expect(await screen.findByText(/김인계님이 삭제를 요청했어요/)).toBeInTheDocument()
    await user.click(screen.getByRole('button', { name: '승인' }))
    const dialog = await screen.findByRole('dialog', { name: '삭제 승인' })
    await user.type(within(dialog).getByLabelText('비밀번호'), 'pw-1234!')
    await user.click(within(dialog).getByRole('button', { name: '승인' }))

    // then
    await screen.findByRole('button', { name: '스페이스 만들기' })
    expect(router.state.location.pathname).toBe('/groups/1/spaces')
    expect(approved).toEqual({ reauth: { password: 'pw-1234!' } })
  })

  it('FE4-23: 담당자가 승인하면 내 스페이스 목록으로 간다', async () => {
    // 근거: 정책 3.4, 이슈 #59 FE4-23 (OWNER가 아니면 그룹 목록을 볼 수 없다)
    // given: OWNER(id 9)가 요청, 내(담당자, id 1)가 승인
    mockSpace({ role: 'ASSIGNEE' })
    mockPending({ ...pending(9), requestedBy: { id: 9, name: '박관리' } })
    server.use(
      http.post(APPROVE_URL, () => new HttpResponse(null, { status: 204 })),
      http.get('*/api/v1/users/me/spaces', () => HttpResponse.json({ items: [], nextCursor: null })),
    )
    const user = userEvent.setup()
    const { router } = renderRoutes(routes, PATH)

    // when
    await user.click(await screen.findByRole('button', { name: '승인' }))
    const dialog = await screen.findByRole('dialog', { name: '삭제 승인' })
    await user.type(within(dialog).getByLabelText('비밀번호'), 'pw-1234!')
    await user.click(within(dialog).getByRole('button', { name: '승인' }))

    // then
    await screen.findByText('담당하거나 인수할 스페이스가 없어요')
    expect(router.state.location.pathname).toBe('/me/spaces')
  })

  it('FE4-23: 사유 없이 거절하면 빈 본문으로 보내고 요청이 사라진다', async () => {
    // 근거: 정책 3.4(사유 선택), 이슈 #59 FE4-23
    // given
    mockSpace({ role: 'OWNER' })
    const state = mockPending(pending(2))
    let body: unknown
    server.use(
      http.post(REJECT_URL, async ({ request }) => {
        body = await request.json()
        state.pending = null
        return new HttpResponse(null, { status: 204 })
      }),
    )
    const user = userEvent.setup()
    renderRoutes(routes, PATH)

    // when
    await user.click(await screen.findByRole('button', { name: '거절' }))
    const dialog = await screen.findByRole('dialog', { name: '삭제 거절' })
    await user.click(within(dialog).getByRole('button', { name: '거절' }))

    // then
    expect(await screen.findByRole('button', { name: '삭제 요청' })).toBeInTheDocument()
    expect(body).toEqual({})
  })

  it('FE4-23: 사유를 입력해 거절하면 reason을 함께 보낸다', async () => {
    // 근거: 정책 3.4, 이슈 #59 FE4-23
    // given
    mockSpace({ role: 'OWNER' })
    const state = mockPending(pending(2))
    let body: unknown
    server.use(
      http.post(REJECT_URL, async ({ request }) => {
        body = await request.json()
        state.pending = null
        return new HttpResponse(null, { status: 204 })
      }),
    )
    const user = userEvent.setup()
    renderRoutes(routes, PATH)

    // when
    await user.click(await screen.findByRole('button', { name: '거절' }))
    const dialog = await screen.findByRole('dialog', { name: '삭제 거절' })
    await user.type(within(dialog).getByLabelText('거절 사유 (선택)'), '아직 쓰는 자료가 있어요')
    await user.click(within(dialog).getByRole('button', { name: '거절' }))

    // then
    expect(await screen.findByRole('button', { name: '삭제 요청' })).toBeInTheDocument()
    expect(body).toEqual({ reason: '아직 쓰는 자료가 있어요' })
  })

  it('FE4-24: 요청자가 철회하면 요청 상태가 해제된다', async () => {
    // 근거: 정책 3.4, 이슈 #59 FE4-24
    // given
    mockSpace({ role: 'ASSIGNEE' })
    const state = mockPending(pending(1))
    let withdrawn = 0
    server.use(
      http.delete(DELETION_REQUEST_URL, () => {
        withdrawn += 1
        state.pending = null
        return new HttpResponse(null, { status: 204 })
      }),
    )
    const user = userEvent.setup()
    renderRoutes(routes, PATH)

    // when
    await user.click(await screen.findByRole('button', { name: '요청 철회' }))

    // then
    expect(await screen.findByRole('button', { name: '삭제 요청' })).toBeInTheDocument()
    expect(screen.queryByText(/승인을 기다리고 있어요/)).not.toBeInTheDocument()
    expect(withdrawn).toBe(1)
  })

  it('FE4-21: 인계 중이면 삭제 요청 버튼이 비활성이다', async () => {
    // 근거: 정책 3.4(HANDOVER_IN_PROGRESS), 이슈 #59 FE4-05
    // given
    mockSpace({ role: 'ASSIGNEE', locked: true })
    mockPending(null)

    // when
    renderRoutes(routes, PATH)

    // then
    expect(await screen.findByRole('button', { name: '삭제 요청' })).toBeDisabled()
  })

  it('FE4-21: 이미 대기 중인 요청이 있다는 409는 문구로 보인다', async () => {
    // 근거: 정책 3.4, 이슈 #59 FE4-21 (DELETION_REQUEST_EXISTS)
    // given: 화면을 연 뒤 상대가 먼저 요청한 상황
    mockSpace({ role: 'OWNER' })
    mockPending(null)
    server.use(http.post(DELETION_REQUEST_URL, () => problem(409, 'DELETION_REQUEST_EXISTS', '이미 있음')))
    const user = userEvent.setup()
    renderRoutes(routes, PATH)

    // when
    await user.click(await screen.findByRole('button', { name: '삭제 요청' }))
    const dialog = await screen.findByRole('dialog', { name: '스페이스 삭제 요청' })
    await user.type(within(dialog).getByLabelText('비밀번호'), 'pw-1234!')
    await user.click(within(dialog).getByRole('button', { name: '삭제 요청' }))

    // then
    expect(await within(dialog).findByText('대기 중인 삭제 요청이 이미 있습니다.')).toBeInTheDocument()
  })
})
