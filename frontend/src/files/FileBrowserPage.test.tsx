import { screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { http, HttpResponse } from 'msw'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { routes } from '../app/routes'
import { problem } from '../test/api'
import { renderRoutes } from '../test/render'
import { server } from '../test/server'
import { setViewportWidth } from '../test/viewport'
import { DOWNLOAD_URL, FOLDERS_URL, ITEM_URL, SPACE_ID, file, folder, mockDrive, mockSpace } from '../test/spacesApi'

const PATH = `/spaces/${SPACE_ID}/files`

function rootTree() {
  return {
    '': [folder(12, '자료'), file(20, '계약서.pdf')],
    '12': [file(21, '명세.pdf', { size: 1_572_864 })],
  }
}

afterEach(() => {
  vi.restoreAllMocks()
})

describe('파일 화면', () => {
  it('FE4-10: 폴더와 파일을 표로 보여 주고, 폴더를 누르면 하위 항목과 경로를 보여 준다', async () => {
    // 근거: 정책 8.1, 이슈 #59 FE4-10
    // given
    mockSpace({ role: 'ASSIGNEE' })
    mockDrive(rootTree())
    const user = userEvent.setup()
    renderRoutes(routes, PATH)

    // when
    const table = await screen.findByRole('table', { name: '파일 목록' })

    // then: 폴더가 먼저, 파일 정보가 보인다
    const rows = within(table).getAllByRole('row').slice(1)
    expect(rows).toHaveLength(2)
    expect(rows[0]).toHaveTextContent('자료')
    expect(rows[0]).toHaveTextContent('폴더')
    expect(rows[1]).toHaveTextContent('계약서.pdf')
    expect(rows[1]).toHaveTextContent('2KB')

    // when
    await user.click(within(table).getByRole('button', { name: '자료' }))

    // then
    const inner = await screen.findByRole('table', { name: '파일 목록' })
    expect(await within(inner).findByText('명세.pdf')).toBeInTheDocument()
    expect(within(inner).queryByText('계약서.pdf')).not.toBeInTheDocument()
    const path = screen.getByRole('navigation', { name: '경로' })
    expect(within(path).getByRole('link', { name: '최상위' })).toBeInTheDocument()
    expect(within(path).getByText('자료')).toBeInTheDocument()
  })

  it('FE4-10: 비어 있는 폴더는 빈 상태를 보여 준다', async () => {
    // 근거: 이슈 #59 FE4-10
    // given
    mockSpace({ role: 'ASSIGNEE' })
    mockDrive({ '': [] })

    // when
    renderRoutes(routes, PATH)

    // then
    expect(await screen.findByText('비어 있는 폴더예요')).toBeInTheDocument()
  })

  it('FE4-10: OWNER는 목록과 내려받기만 쓰고 쓰기 버튼은 보지 못한다', async () => {
    // 근거: 정책 4.2(OWNER는 읽기), 이슈 #59 FE4-10
    // given
    mockSpace({ role: 'OWNER' })
    mockDrive(rootTree())

    // when
    renderRoutes(routes, PATH)

    // then
    const table = await screen.findByRole('table', { name: '파일 목록' })
    expect(within(table).getByRole('button', { name: '계약서.pdf 내려받기' })).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: '폴더 만들기' })).not.toBeInTheDocument()
    expect(screen.queryByRole('button', { name: '파일 올리기' })).not.toBeInTheDocument()
    expect(within(table).queryByRole('button', { name: '계약서.pdf 삭제' })).not.toBeInTheDocument()
  })

  it('FE4-05: 인계 중이면 담당자도 쓰기 버튼이 비활성이다', async () => {
    // 근거: 정책 4.2, 이슈 #59 FE4-05(화면 전체 적용)
    // given
    mockSpace({ role: 'ASSIGNEE', locked: true })
    mockDrive(rootTree())

    // when
    renderRoutes(routes, PATH)

    // then
    const table = await screen.findByRole('table', { name: '파일 목록' })
    expect(screen.getByRole('button', { name: '폴더 만들기' })).toBeDisabled()
    expect(screen.getByRole('button', { name: '파일 올리기' })).toBeDisabled()
    expect(within(table).getByRole('button', { name: '계약서.pdf 삭제' })).toBeDisabled()
    expect(within(table).getByRole('button', { name: '계약서.pdf 내려받기' })).toBeEnabled()
  })

  it('FE4-11: 폴더 이름을 입력해 만들면 목록에 추가된다', async () => {
    // 근거: 정책 8.3, 이슈 #59 FE4-11
    // given
    mockSpace({ role: 'ASSIGNEE' })
    const drive = mockDrive(rootTree())
    let posted: unknown
    server.use(
      http.post(FOLDERS_URL, async ({ request }) => {
        posted = await request.json()
        drive.add('', folder(30, '보고서'))
        return HttpResponse.json(folder(30, '보고서'), { status: 201 })
      }),
    )
    const user = userEvent.setup()
    renderRoutes(routes, PATH)

    // when
    await user.click(await screen.findByRole('button', { name: '폴더 만들기' }))
    const dialog = await screen.findByRole('dialog', { name: '폴더 만들기' })
    await user.type(within(dialog).getByLabelText('폴더 이름'), '보고서')
    await user.click(within(dialog).getByRole('button', { name: '만들기' }))

    // then
    expect(await screen.findByText('보고서')).toBeInTheDocument()
    expect(posted).toEqual({ name: '보고서' })
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument()
  })

  it('FE4-11: 폴더 안에서 만들면 parentId를 함께 보낸다', async () => {
    // 근거: 정책 8.3, 이슈 #59 FE4-11
    // given
    mockSpace({ role: 'ASSIGNEE' })
    const drive = mockDrive(rootTree())
    let posted: unknown
    server.use(
      http.post(FOLDERS_URL, async ({ request }) => {
        posted = await request.json()
        drive.add('12', folder(31, '2026'))
        return HttpResponse.json(folder(31, '2026'), { status: 201 })
      }),
    )
    const user = userEvent.setup()
    renderRoutes(routes, `${PATH}?folder=12`)

    // when
    await user.click(await screen.findByRole('button', { name: '폴더 만들기' }))
    const dialog = await screen.findByRole('dialog', { name: '폴더 만들기' })
    await user.type(within(dialog).getByLabelText('폴더 이름'), '2026')
    await user.click(within(dialog).getByRole('button', { name: '만들기' }))

    // then
    expect(await screen.findByText('2026')).toBeInTheDocument()
    expect(posted).toEqual({ name: '2026', parentId: 12 })
  })

  it('FE4-11: 같은 이름이 있으면 409 NAME_CONFLICT 문구를 창 안에 보여 준다', async () => {
    // 근거: 정책 8.3, 이슈 #59 FE4-11
    // given
    mockSpace({ role: 'ASSIGNEE' })
    mockDrive(rootTree())
    server.use(http.post(FOLDERS_URL, () => problem(409, 'NAME_CONFLICT', '이름 중복')))
    const user = userEvent.setup()
    renderRoutes(routes, PATH)

    // when
    await user.click(await screen.findByRole('button', { name: '폴더 만들기' }))
    const dialog = await screen.findByRole('dialog', { name: '폴더 만들기' })
    await user.type(within(dialog).getByLabelText('폴더 이름'), '자료')
    await user.click(within(dialog).getByRole('button', { name: '만들기' }))

    // then
    expect(await within(dialog).findByText('같은 폴더에 같은 이름이 있습니다. 다른 이름을 써 주세요.')).toBeInTheDocument()
  })

  it('FE4-16: 삭제하면 휴지통으로 보내고 목록에서 사라진다', async () => {
    // 근거: 정책 8.5, 이슈 #59 FE4-16
    // given
    mockSpace({ role: 'ASSIGNEE' })
    const drive = mockDrive(rootTree())
    let deleted: string | undefined
    server.use(
      http.delete(ITEM_URL, ({ params }) => {
        deleted = String(params.itemId)
        drive.remove(20)
        return HttpResponse.json({ movedCount: 1 })
      }),
    )
    const user = userEvent.setup()
    renderRoutes(routes, PATH)

    // when
    const table = await screen.findByRole('table', { name: '파일 목록' })
    await user.click(within(table).getByRole('button', { name: '계약서.pdf 삭제' }))

    // then
    await within(table).findByText('자료')
    expect(within(table).queryByText('계약서.pdf')).not.toBeInTheDocument()
    expect(deleted).toBe('20')
  })

  it('FE4-16: 삭제가 인계 중 409로 거절되면 오류 문구를 보여 준다', async () => {
    // 근거: 정책 4.2, 이슈 #59 FE4-16
    // given: 화면을 연 뒤 인계가 시작된 상황
    mockSpace({ role: 'ASSIGNEE' })
    mockDrive(rootTree())
    server.use(http.delete(ITEM_URL, () => problem(409, 'HANDOVER_IN_PROGRESS', '인계 중')))
    const user = userEvent.setup()
    renderRoutes(routes, PATH)

    // when
    const table = await screen.findByRole('table', { name: '파일 목록' })
    await user.click(within(table).getByRole('button', { name: '계약서.pdf 삭제' }))

    // then
    expect(await screen.findByText('인계가 진행 중이라 변경할 수 없습니다. 인계가 끝나거나 취소된 뒤 다시 시도해 주세요.')).toBeInTheDocument()
    expect(within(table).getByText('계약서.pdf')).toBeInTheDocument()
  })

  it('FE4-17: 내려받기는 ATTACHMENT 주소를 발급받아 새 창으로 연다', async () => {
    // 근거: 정책 8.6, 이슈 #59 FE4-17
    // given
    mockSpace({ role: 'RECEIVER' })
    mockDrive(rootTree())
    const bodies: unknown[] = []
    server.use(
      http.post(DOWNLOAD_URL, async ({ request }) => {
        bodies.push(await request.json())
        return HttpResponse.json({ url: 'https://files.example.com/a?sig=1', expiresAt: '2026-12-17T00:05:00Z' })
      }),
    )
    const open = vi.spyOn(window, 'open').mockReturnValue(null)
    const user = userEvent.setup()
    renderRoutes(routes, PATH)

    // when
    await user.click(await screen.findByRole('button', { name: '계약서.pdf 내려받기' }))

    // then
    await vi.waitFor(() => expect(open).toHaveBeenCalledWith('https://files.example.com/a?sig=1', '_blank', 'noopener'))
    expect(bodies).toEqual([{ disposition: 'ATTACHMENT' }])
  })

  it('FE4-17: 열람은 INLINE 주소로 열고, INLINE_NOT_ALLOWED면 내려받기 주소로 대체한다', async () => {
    // 근거: 정책 8.6, 이슈 #59 FE4-17
    // given
    mockSpace({ role: 'RECEIVER' })
    mockDrive(rootTree())
    const bodies: { disposition?: string }[] = []
    server.use(
      http.post(DOWNLOAD_URL, async ({ request }) => {
        const body = (await request.json()) as { disposition?: string }
        bodies.push(body)
        if (body.disposition === 'INLINE') return problem(400, 'INLINE_NOT_ALLOWED', '바로 열 수 없음')
        return HttpResponse.json({ url: 'https://files.example.com/b?sig=2', expiresAt: '2026-12-17T00:05:00Z' })
      }),
    )
    const open = vi.spyOn(window, 'open').mockReturnValue(null)
    const user = userEvent.setup()
    renderRoutes(routes, PATH)

    // when
    await user.click(await screen.findByRole('button', { name: '계약서.pdf 열람' }))

    // then
    await vi.waitFor(() => expect(open).toHaveBeenCalledWith('https://files.example.com/b?sig=2', '_blank', 'noopener'))
    expect(bodies.map((body) => body.disposition)).toEqual(['INLINE', 'ATTACHMENT'])
  })

  it('FE4-17: 바로 열 수 없는 파일에는 열람 버튼이 없다', async () => {
    // 근거: 정책 8.6, 이슈 #59 FE4-17
    // given
    mockSpace({ role: 'RECEIVER' })
    mockDrive({ '': [file(22, '자료.zip', { contentType: 'application/zip', inlineViewable: false })] })

    // when
    renderRoutes(routes, PATH)

    // then
    expect(await screen.findByRole('button', { name: '자료.zip 내려받기' })).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: '자료.zip 열람' })).not.toBeInTheDocument()
  })

  it('FE4-25: 모바일 폭에서는 업로드·폴더 만들기 대신 PC 편집 안내를 보이고 목록 열람은 된다', async () => {
    // 근거: docs/intent/프론트-화면-구조.md(모바일은 읽기만), 이슈 #59 FE4-25
    // given
    setViewportWidth(375)
    mockSpace({ role: 'ASSIGNEE' })
    mockDrive(rootTree())

    // when
    renderRoutes(routes, PATH)

    // then
    const table = await screen.findByRole('table', { name: '파일 목록' })
    expect(screen.getByText('PC에서 편집할 수 있어요')).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: '파일 올리기' })).not.toBeInTheDocument()
    expect(screen.queryByRole('button', { name: '폴더 만들기' })).not.toBeInTheDocument()
    expect(within(table).queryByRole('button', { name: '계약서.pdf 삭제' })).not.toBeInTheDocument()
    expect(within(table).getByRole('button', { name: '계약서.pdf 내려받기' })).toBeInTheDocument()
  })
})
