import { screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { http, HttpResponse } from 'msw'
import { describe, expect, it } from 'vitest'
import { routes } from '../../app/routes'
import { summary } from '../../test/handoverApi'
import { renderRoutes } from '../../test/render'
import { server } from '../../test/server'
import { HANDOVERS_URL, SPACE_ID, mockSpace } from '../../test/spacesApi'

const PATH = `/spaces/${SPACE_ID}/handovers`

function mockPages(pages: Record<number, ReturnType<typeof summary>[]>, totalPages: number) {
  const requested: number[] = []
  server.use(
    http.get(HANDOVERS_URL, ({ request }) => {
      const url = new URL(request.url)
      const page = Number(url.searchParams.get('page') ?? 1)
      if (url.searchParams.get('size') !== '1') requested.push(page)
      return HttpResponse.json({ content: pages[page] ?? [], page, size: 20, totalElements: 21, totalPages })
    }),
  )
  return requested
}

describe('인계 기록 목록 화면', () => {
  it('FE7-15: 상태·시작·종료를 보이고 다음 쪽으로 넘어간다', async () => {
    // 근거: 정책 5.6, 이슈 #62 FE7-15
    // given
    mockSpace({ role: 'OWNER' })
    const requested = mockPages(
      {
        1: [summary(4), summary(3, { status: 'CANCELED', cancelReason: 'REJECTED', endedAt: '2026-10-05T00:00:00Z', startedAt: '2026-10-01T00:00:00Z' })],
        2: [summary(2, { startedAt: '2026-09-01T00:00:00Z', endedAt: '2026-09-02T00:00:00Z' })],
      },
      2,
    )
    const user = userEvent.setup()

    // when
    renderRoutes(routes, PATH)

    // then
    const table = await screen.findByRole('table', { name: '인계 기록' })
    const rows = within(table).getAllByRole('row').slice(1)
    expect(rows).toHaveLength(2)
    expect(rows[0]).toHaveTextContent('완료')
    expect(rows[0]).toHaveTextContent('2026-11-01 09:00')
    expect(rows[0]).toHaveTextContent('2026-11-03 09:00')
    expect(rows[1]).toHaveTextContent('취소')
    expect(within(rows[0]!).getByRole('link', { name: '완료' })).toHaveAttribute('href', '/handovers/4')

    // when
    await user.click(screen.getByRole('button', { name: '다음' }))

    // then
    expect(await within(await screen.findByRole('table', { name: '인계 기록' })).findByText('2026-09-01 09:00')).toBeInTheDocument()
    expect(requested).toContain(2)
  })

  it('FE7-15: 기록이 없으면 빈 상태를 안내하고 담당자에게는 인계 시작 링크를 보인다', async () => {
    // 근거: 정책 5.6, 이슈 #62 FE7-15
    // given
    mockSpace({ role: 'ASSIGNEE' })
    mockPages({}, 1)

    // when
    renderRoutes(routes, PATH)

    // then
    expect(await screen.findByText('인계 기록이 없어요')).toBeInTheDocument()
    expect(screen.queryByRole('table', { name: '인계 기록' })).not.toBeInTheDocument()
    expect(screen.getByRole('link', { name: '인계 시작' })).toHaveAttribute('href', `/spaces/${SPACE_ID}/handovers/new`)
  })
})
