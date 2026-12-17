import { screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { http, HttpResponse } from 'msw'
import { describe, expect, it } from 'vitest'
import { routes } from '../app/routes'
import { problem } from '../test/api'
import { renderRoutes } from '../test/render'
import { server } from '../test/server'
import { RESTORE_URL, SPACE_ID, TRASH_ITEM_URL, TRASH_URL, mockSpace, trashItem, type TrashItem } from '../test/spacesApi'

const PATH = `/spaces/${SPACE_ID}/trash`

function mockTrash(initial: TrashItem[]) {
  const state = { items: initial }
  server.use(http.get(TRASH_URL, () => HttpResponse.json(state.items)))
  return state
}

describe('휴지통 화면', () => {
  it('FE4-18: 복구하면 POST 뒤 목록에서 사라지고 복구된 이름을 알려 준다', async () => {
    // 근거: 정책 8.5, 이슈 #59 FE4-18
    // given
    mockSpace({ role: 'ASSIGNEE' })
    const state = mockTrash([trashItem(30, '계약서.pdf', { originalPath: '/자료' }), trashItem(31, '메모.txt')])
    let restored: string | undefined
    server.use(
      http.post(RESTORE_URL, ({ params }) => {
        restored = String(params.itemId)
        state.items = state.items.filter((item) => item.id !== 30)
        return HttpResponse.json({ id: 30, name: '계약서 (1).pdf', parentId: 12 })
      }),
    )
    const user = userEvent.setup()
    renderRoutes(routes, PATH)

    // when
    const table = await screen.findByRole('table', { name: '휴지통 목록' })
    expect(within(table).getByText('/자료')).toBeInTheDocument()
    await user.click(within(table).getByRole('button', { name: '계약서.pdf 복구' }))

    // then
    expect(await screen.findByRole('status')).toHaveTextContent('계약서 (1).pdf')
    expect(within(table).queryByText('계약서.pdf')).not.toBeInTheDocument()
    expect(within(table).getByText('메모.txt')).toBeInTheDocument()
    expect(restored).toBe('30')
  })

  it('FE4-18: 복구가 409로 거절되면 안내 문구를 보여 주고 항목은 남는다', async () => {
    // 근거: 정책 8.5, 이슈 #59 FE4-18 (409)
    // given
    mockSpace({ role: 'ASSIGNEE' })
    mockTrash([trashItem(30, '계약서.pdf')])
    server.use(http.post(RESTORE_URL, () => problem(409, 'NAME_CONFLICT', '이름 중복')))
    const user = userEvent.setup()
    renderRoutes(routes, PATH)

    // when
    const table = await screen.findByRole('table', { name: '휴지통 목록' })
    await user.click(within(table).getByRole('button', { name: '계약서.pdf 복구' }))

    // then
    expect(await screen.findByText('같은 폴더에 같은 이름이 있습니다. 다른 이름을 써 주세요.')).toBeInTheDocument()
    expect(within(table).getByText('계약서.pdf')).toBeInTheDocument()
  })

  it('FE4-19: 영구 삭제는 확인 창에서 확정해야 DELETE를 보낸다', async () => {
    // 근거: 정책 8.5, 이슈 #59 FE4-19
    // given
    mockSpace({ role: 'ASSIGNEE' })
    const state = mockTrash([trashItem(30, '계약서.pdf'), trashItem(31, '메모.txt')])
    const deleted: string[] = []
    server.use(
      http.delete(TRASH_ITEM_URL, ({ params }) => {
        deleted.push(String(params.itemId))
        state.items = state.items.filter((item) => String(item.id) !== params.itemId)
        return new HttpResponse(null, { status: 204 })
      }),
    )
    const user = userEvent.setup()
    renderRoutes(routes, PATH)
    const table = await screen.findByRole('table', { name: '휴지통 목록' })

    // when: 취소하면 보내지 않는다
    await user.click(within(table).getByRole('button', { name: '계약서.pdf 영구 삭제' }))
    let dialog = await screen.findByRole('dialog', { name: '영구 삭제' })
    expect(dialog).toHaveTextContent('계약서.pdf')
    await user.click(within(dialog).getByRole('button', { name: '취소' }))
    expect(deleted).toEqual([])

    // when: 확정
    await user.click(within(table).getByRole('button', { name: '계약서.pdf 영구 삭제' }))
    dialog = await screen.findByRole('dialog', { name: '영구 삭제' })
    await user.click(within(dialog).getByRole('button', { name: '영구 삭제' }))

    // then
    await within(table).findByText('메모.txt')
    expect(within(table).queryByText('계약서.pdf')).not.toBeInTheDocument()
    expect(deleted).toEqual(['30'])
  })

  it('FE4-19: 휴지통 비우기는 확인 창 뒤에 전체 DELETE를 보내고 빈 상태가 된다', async () => {
    // 근거: 정책 8.5, 이슈 #59 FE4-19
    // given
    mockSpace({ role: 'ASSIGNEE' })
    const state = mockTrash([trashItem(30, '계약서.pdf'), trashItem(31, '메모.txt')])
    let emptied = 0
    server.use(
      http.delete(TRASH_URL, () => {
        emptied += 1
        state.items = []
        return new HttpResponse(null, { status: 204 })
      }),
    )
    const user = userEvent.setup()
    renderRoutes(routes, PATH)

    // when
    await user.click(await screen.findByRole('button', { name: '휴지통 비우기' }))
    const dialog = await screen.findByRole('dialog', { name: '휴지통 비우기' })
    await user.click(within(dialog).getByRole('button', { name: '비우기' }))

    // then
    expect(await screen.findByText('휴지통이 비어 있어요')).toBeInTheDocument()
    expect(emptied).toBe(1)
  })

  it('FE4-20: 휴지통이 비어 있으면 빈 상태를 보여 주고 비우기 버튼을 막는다', async () => {
    // 근거: 이슈 #59 FE4-20
    // given
    mockSpace({ role: 'ASSIGNEE' })
    mockTrash([])

    // when
    renderRoutes(routes, PATH)

    // then
    expect(await screen.findByText('휴지통이 비어 있어요')).toBeInTheDocument()
    expect(screen.queryByRole('table', { name: '휴지통 목록' })).not.toBeInTheDocument()
    expect(screen.getByRole('button', { name: '휴지통 비우기' })).toBeDisabled()
  })

  it('FE4-19: 인계 중이면 휴지통 조회가 409라 안내를 보여 준다', async () => {
    // 근거: 정책 8.5(인계 중 조회까지 409), 이슈 #59 FE4-05
    // given: 인계 기록 조회와 휴지통 조회 시점이 어긋난 상황
    mockSpace({ role: 'ASSIGNEE' })
    server.use(http.get(TRASH_URL, () => problem(409, 'HANDOVER_IN_PROGRESS', '인계 중')))

    // when
    renderRoutes(routes, PATH)

    // then
    expect(await screen.findByText('인계가 진행 중이라 변경할 수 없습니다. 인계가 끝나거나 취소된 뒤 다시 시도해 주세요.')).toBeInTheDocument()
  })

  it('FE4-18: 담당자가 아니면 휴지통을 부르지 않고 담당자만 볼 수 있다는 안내를 보여 준다', async () => {
    // 근거: 정책 8.5(휴지통은 담당자만), 이슈 #59 FE4-18
    // given: 휴지통 API를 등록하지 않아 부르면 실패한다
    mockSpace({ role: 'OWNER' })

    // when
    renderRoutes(routes, PATH)

    // then
    expect(await screen.findByText('휴지통은 담당자만 볼 수 있어요')).toBeInTheDocument()
  })
})
