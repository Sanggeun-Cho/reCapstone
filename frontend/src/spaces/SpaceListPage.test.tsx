import { screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { http, HttpResponse } from 'msw'
import { describe, expect, it } from 'vitest'
import { routes } from '../app/routes'
import { problem } from '../test/api'
import { GROUP_URL, groupDetail, mockSignedIn } from '../test/groupsApi'
import { renderRoutes } from '../test/render'
import { server } from '../test/server'
import { SPACES_URL } from '../test/spacesApi'

type Row = { id: number; name: string; assignee?: { id: number; name: string }; deletionPending: boolean; ongoingHandoverId?: number }

function pageOf(rows: Row[]) {
  return { content: rows, page: 1, size: 20, totalElements: rows.length, totalPages: 1 }
}

function mockGroup(ownerId: number) {
  mockSignedIn()
  server.use(http.get(GROUP_URL, () => HttpResponse.json(groupDetail({ owner: { id: ownerId, name: '박관리' } }))))
}

describe('그룹의 스페이스 목록 화면', () => {
  it('FE4-01: OWNER가 스페이스를 만들면 201 뒤 목록에 추가된다', async () => {
    // 근거: 정책 3.1, 이슈 #59 FE4-01
    // given
    mockGroup(1)
    let rows: Row[] = [{ id: 7, name: '재무 스페이스', assignee: { id: 2, name: '김인계' }, deletionPending: false }]
    let posted: unknown
    server.use(
      http.get(SPACES_URL, () => HttpResponse.json(pageOf(rows))),
      http.post(SPACES_URL, async ({ request }) => {
        posted = await request.json()
        rows = [...rows, { id: 8, name: '인사 스페이스', deletionPending: false }]
        return HttpResponse.json({ id: 8, name: '인사 스페이스' }, { status: 201 })
      }),
    )
    const user = userEvent.setup()
    renderRoutes(routes, '/groups/1/spaces')
    const table = await screen.findByRole('table', { name: '스페이스 목록' })
    expect(within(table).getByText('재무 스페이스')).toBeInTheDocument()

    // when
    await user.click(screen.getByRole('button', { name: '스페이스 만들기' }))
    const dialog = await screen.findByRole('dialog', { name: '스페이스 만들기' })
    await user.type(within(dialog).getByLabelText('스페이스 이름'), '인사 스페이스')
    await user.click(within(dialog).getByRole('button', { name: '만들기' }))

    // then
    expect(await within(await screen.findByRole('table', { name: '스페이스 목록' })).findByText('인사 스페이스')).toBeInTheDocument()
    expect(posted).toEqual({ name: '인사 스페이스' })
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument()
  })

  it('FE4-02: 이름이 공백이면 400 필드 오류를 입력 칸 아래에 보여 준다', async () => {
    // 근거: 정책 3.1, 이슈 #59 FE4-02
    // given
    mockGroup(1)
    let posts = 0
    server.use(
      http.get(SPACES_URL, () => HttpResponse.json(pageOf([]))),
      http.post(SPACES_URL, () => {
        posts += 1
        return problem(400, 'INVALID_INPUT', '입력 오류', { errors: [{ field: 'name', message: '스페이스 이름을 입력해 주세요.' }] })
      }),
    )
    const user = userEvent.setup()
    renderRoutes(routes, '/groups/1/spaces')

    // when
    await user.click(await screen.findByRole('button', { name: '스페이스 만들기' }))
    const dialog = await screen.findByRole('dialog', { name: '스페이스 만들기' })
    await user.type(within(dialog).getByLabelText('스페이스 이름'), '   ')
    await user.click(within(dialog).getByRole('button', { name: '만들기' }))

    // then
    expect(await within(dialog).findByText('스페이스 이름을 입력해 주세요.')).toBeInTheDocument()
    expect(within(dialog).getByLabelText('스페이스 이름')).toHaveAttribute('aria-invalid', 'true')
    expect(posts).toBe(1)
  })

  it('FE4-03: 일반 멤버에게는 만들기 버튼이 없고 OWNER만 볼 수 있다는 안내를 보여 준다', async () => {
    // 근거: 정책 4.3(목록은 OWNER만), 이슈 #59 FE4-03
    // given: 그룹 OWNER는 다른 사람(id 9). 목록 API는 OWNER 전용이라 부르지 않는다(등록하지 않아 부르면 실패한다)
    mockGroup(9)

    // when
    renderRoutes(routes, '/groups/1/spaces')

    // then
    expect(await screen.findByText(/OWNER만 스페이스 목록을 볼 수 있어요/)).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: '스페이스 만들기' })).not.toBeInTheDocument()
    expect(screen.queryByRole('table', { name: '스페이스 목록' })).not.toBeInTheDocument()
  })

  it('FE4-03: OWNER가 목록을 받을 때 403이 오면 권한 안내를 보여 준다', async () => {
    // 근거: 이슈 #59 FE4-03 (403 시 안내)
    // given
    mockGroup(1)
    server.use(http.get(SPACES_URL, () => problem(403, 'ACCESS_DENIED', '권한 없음')))

    // when
    renderRoutes(routes, '/groups/1/spaces')

    // then
    expect(await screen.findByText('이 작업을 할 권한이 없습니다.')).toBeInTheDocument()
  })
})
