import { screen, within } from '@testing-library/react'
import { http, HttpResponse } from 'msw'
import { describe, expect, it } from 'vitest'
import { mySpace, SPACES_URL } from '../test/dashboardApi'
import { renderRoutes } from '../test/render'
import { server } from '../test/server'
import { OngoingHandoverCard } from './OngoingHandoverCard'

const EXPIRES = '2026-12-24T05:00:00Z'

function mockSpaces(content: unknown[]) {
  server.use(http.get(SPACES_URL, () => HttpResponse.json({ content, page: 1, size: 7, totalElements: content.length, totalPages: 1 })))
}

function renderCard() {
  return renderRoutes(
    [
      { path: '/', element: <OngoingHandoverCard /> },
      { path: '/handovers/:handoverId', element: <p>인계 상세 화면</p> },
    ],
    '/',
  )
}

describe('진행 중인 인계 카드', () => {
  it('FE2-03: 인계 상태가 한국어 라벨로 표시된다', async () => {
    // 근거: 이슈 #57 화면 설계 "상태 ASSIGNOR_TURN/RECEIVER_TURN/ADMIN_TURN을 한국어 라벨로", 정책 5.3
    // given
    mockSpaces([
      mySpace(1, { name: '회계 담당', ongoingHandover: { id: 101, status: 'ASSIGNOR_TURN', expiresAt: EXPIRES } }),
      mySpace(2, { name: '인사 담당', ongoingHandover: { id: 102, status: 'RECEIVER_TURN', expiresAt: EXPIRES } }),
      mySpace(3, { name: '총무 담당', ongoingHandover: { id: 103, status: 'ADMIN_TURN', expiresAt: EXPIRES } }),
    ])

    // when
    renderCard()

    // then
    const items = await screen.findAllByRole('link')
    expect(items).toHaveLength(3)
    expect(items[0]).toHaveTextContent('회계 담당')
    expect(items[0]).toHaveTextContent('인계자 차례')
    expect(items[1]).toHaveTextContent('인수자 차례')
    expect(items[2]).toHaveTextContent('관리자 차례')
    expect(items[0]).toHaveTextContent('2026-12-24 14:00')
    expect(items[0]).toHaveAttribute('href', '/handovers/101')
    expect(screen.queryByText(/ASSIGNOR_TURN|RECEIVER_TURN|ADMIN_TURN/)).not.toBeInTheDocument()
  })

  it('FE2-03: 진행 중인 인계가 없는 스페이스는 카드에 나오지 않는다', async () => {
    // 근거: 이슈 #57 화면 설계 "진행 중인 인계 카드", 확인 필요 해소(내 스페이스 응답에서 ongoingHandover가 있는 것만 모은다)
    // given
    mockSpaces([
      mySpace(1, { name: '회계 담당' }),
      mySpace(2, { name: '인사 담당', ongoingHandover: { id: 102, status: 'RECEIVER_TURN', expiresAt: EXPIRES } }),
    ])

    // when
    renderCard()

    // then
    const list = await screen.findAllByRole('link')
    expect(list).toHaveLength(1)
    expect(within(list[0]!).getByText('인사 담당')).toBeInTheDocument()
    expect(screen.queryByText('회계 담당')).not.toBeInTheDocument()
  })

  it('FE2-03: 스페이스는 있지만 진행 중인 인계가 하나도 없으면 빈 상태 안내가 나온다', async () => {
    // 근거: 이슈 #57 화면 설계 "빈 상태: 각 카드마다 안내"
    // given
    mockSpaces([mySpace(1, { name: '회계 담당' })])

    // when
    renderCard()

    // then
    expect(await screen.findByText('진행 중인 인계가 없어요')).toBeInTheDocument()
  })

  it('진행 중인 인계는 기한이 가까운 순으로 요청한다', async () => {
    // 근거: 이슈 #57 확인 필요 해소 — dashboard/spaces는 sort=DEADLINE이면 진행 중 인계가 있는 스페이스를 기한 순으로 앞에 둔다
    // given
    let sort: string | null = null
    server.use(
      http.get(SPACES_URL, ({ request }) => {
        sort = new URL(request.url).searchParams.get('sort')
        return HttpResponse.json({ content: [], page: 1, size: 7, totalElements: 0, totalPages: 0 })
      }),
    )

    // when
    renderCard()
    await screen.findByText('진행 중인 인계가 없어요')

    // then
    expect(sort).toBe('DEADLINE')
  })
})
