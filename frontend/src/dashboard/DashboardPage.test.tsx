import { screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { delay, http, HttpResponse } from 'msw'
import { describe, expect, it } from 'vitest'
import { routes } from '../app/routes'
import { problem } from '../test/api'
import {
  INVITATIONS_URL,
  mockDashboardApi,
  mySpace,
  notification,
  NOTIFICATIONS_URL,
  SPACES_URL,
  TURNS_URL,
  turn,
} from '../test/dashboardApi'
import { renderRoutes } from '../test/render'
import { server } from '../test/server'
import { setViewportWidth } from '../test/viewport'
import { DashboardPage } from './DashboardPage'

const pageRoutes = [
  { path: '/', element: <DashboardPage /> },
  { path: '/handovers/:handoverId', element: <p>인계 상세 화면</p> },
  { path: '/groups', element: <p>그룹 목록 화면</p> },
  { path: '/login', element: <h1>로그인</h1> },
]

const card = (name: string) => screen.getByRole('region', { name })

describe('대시보드', () => {
  it('FE2-01: 서명 차례 2건이 카드에 스페이스·인계자·인수자·만료 시각과 함께 나온다', async () => {
    // 근거: 이슈 #57 화면 설계 "내 서명 차례 … 스페이스, 인계자, 인수자, 만료 시각", 정책 5.3
    // given
    mockDashboardApi({
      turns: [
        turn(1, { space: { id: 11, name: '회계 담당' }, assignor: { id: 2, name: '김인계', withdrawn: false }, receiver: { id: 3, name: '이인수', withdrawn: false }, expiresAt: '2026-12-24T05:00:00Z' }),
        turn(2, { space: { id: 12, name: '인사 담당' } }),
      ],
    })

    // when
    renderRoutes(pageRoutes, '/')

    // then
    const region = card('내 서명 차례')
    const links = await within(region).findAllByRole('link')
    expect(links).toHaveLength(2)
    expect(links[0]).toHaveTextContent('회계 담당')
    expect(links[0]).toHaveTextContent('김인계')
    expect(links[0]).toHaveTextContent('이인수')
    // 2026-12-24T05:00Z = 한국 시간 14:00
    expect(links[0]).toHaveTextContent('2026-12-24 14:00')
    expect(links[1]).toHaveTextContent('인사 담당')
  })

  it('FE2-02: 서명 차례 항목을 누르면 해당 인계 상세 경로로 이동한다', async () => {
    // 근거: 이슈 #57 화면 설계 "항목 클릭은 FE-7 인계 상세로 이동"
    // given
    mockDashboardApi({ turns: [turn(5, { space: { id: 15, name: '회계 담당' } })] })
    const { router } = renderRoutes(pageRoutes, '/')
    const user = userEvent.setup()

    // when
    await user.click(await within(card('내 서명 차례')).findByRole('link', { name: /회계 담당/ }))

    // then
    expect(router.state.location.pathname).toBe('/handovers/5')
    expect(await screen.findByText('인계 상세 화면')).toBeInTheDocument()
  })

  it('FE2-04: 모든 목록이 비면 카드마다 빈 상태 안내가 나오고 스페이스 카드에는 그룹 만들기 링크가 있다', async () => {
    // 근거: 이슈 #57 화면 설계 "빈 상태: 각 카드마다 안내와 다음 행동 링크(그룹 만들기 등)"
    // given
    mockDashboardApi()

    // when
    const { router } = renderRoutes(pageRoutes, '/')

    // then
    expect(await within(card('내 서명 차례')).findByText('지금 서명할 차례가 없어요')).toBeInTheDocument()
    expect(await within(card('진행 중인 인계')).findByText('진행 중인 인계가 없어요')).toBeInTheDocument()
    expect(await within(card('새 알림')).findByText('새 알림이 없어요')).toBeInTheDocument()
    const spaces = card('최근 스페이스')
    expect(await within(spaces).findByText('아직 스페이스가 없어요')).toBeInTheDocument()
    await userEvent.click(within(spaces).getByRole('link', { name: '그룹 만들기' }))
    expect(router.state.location.pathname).toBe('/groups')
  })

  it('FE2-05: 응답이 늦으면 카드마다 스켈레톤이 나온다', async () => {
    // 근거: 이슈 #57 테스트 명세 FE2-05
    // given: 모든 API가 응답하지 않는다
    server.use(
      http.get(TURNS_URL, () => delay('infinite')),
      http.get(SPACES_URL, () => delay('infinite')),
      http.get(NOTIFICATIONS_URL, () => delay('infinite')),
      http.get('*/api/v1/notifications/unread-count', () => delay('infinite')),
      http.get(INVITATIONS_URL, () => delay('infinite')),
    )

    // when
    renderRoutes(pageRoutes, '/')

    // then
    for (const name of ['내 서명 차례', '진행 중인 인계', '새 알림', '최근 스페이스']) {
      expect(within(card(name)).getByRole('status')).toBeInTheDocument()
    }
  })

  it('FE2-06: 한 API만 500이면 그 카드만 오류와 다시 시도를 보이고 나머지는 정상이다', async () => {
    // 근거: 이슈 #57 테스트 명세 FE2-06
    // given: 서명 차례만 500, 그 밖에는 데이터가 있다
    mockDashboardApi({ recentSpaces: [mySpace(3, { name: '총무 담당' })], notifications: [notification(1)], unread: 1 })
    let fail = true
    server.use(
      http.get(TURNS_URL, () => (fail ? problem(500, 'INTERNAL_ERROR') : HttpResponse.json({ items: [turn(1)] }))),
    )
    const user = userEvent.setup()

    // when
    renderRoutes(pageRoutes, '/')

    // then: 서명 차례 카드만 오류
    const turns = card('내 서명 차례')
    expect(await within(turns).findByRole('alert')).toBeInTheDocument()
    expect(within(await screen.findByRole('region', { name: '최근 스페이스' })).getByText('총무 담당')).toBeInTheDocument()
    expect(within(card('새 알림')).getByText('알림 문구 1')).toBeInTheDocument()
    expect(screen.getAllByRole('alert')).toHaveLength(1)

    // when: 다시 시도
    fail = false
    await user.click(within(turns).getByRole('button', { name: '다시 시도' }))

    // then: 그 카드가 복구된다
    expect(await within(turns).findByRole('link', { name: /회계 담당/ })).toBeInTheDocument()
  })

  it('FE2-14: 내 정보 조회가 401이면 대시보드 진입 시 로그인 화면으로 이동한다', async () => {
    // 근거: 이슈 #57 테스트 명세 FE2-14, 이슈 #55 인증 보호
    // given
    server.use(http.get('*/api/v1/users/me', () => problem(401, 'UNAUTHENTICATED', '로그인이 필요합니다.')))

    // when
    const { router } = renderRoutes(routes, '/')

    // then
    expect(await screen.findByRole('heading', { name: '로그인' })).toBeInTheDocument()
    expect(router.state.location.pathname).toBe('/login')
  })

  it('FE2-14: 화면을 보는 중 카드 API가 401이면 로그인 화면으로 이동한다', async () => {
    // 근거: 이슈 #57 테스트 명세 FE2-14 (세션이 도중에 끝난 경우, 명세에 없는 경로를 더함)
    // given: 내 정보는 아직 유효하지만 서명 차례 조회에서 401
    mockDashboardApi()
    server.use(http.get(TURNS_URL, () => problem(401, 'UNAUTHENTICATED', '로그인이 필요합니다.')))

    // when
    const { router } = renderRoutes(pageRoutes, '/')

    // then
    expect(await screen.findByRole('heading', { name: '로그인' })).toBeInTheDocument()
    expect(router.state.location.pathname).toBe('/login')
  })

  it('FE2-15: 모바일 폭에서도 네 카드가 모두 나오고 한 열로 쌓이며 PC 편집 안내는 없다', async () => {
    // 근거: 이슈 #57 화면 설계 "모바일: 카드가 세로로 쌓인다. 알림·서명 차례 모두 지원", docs/intent/프론트-화면-구조.md "작성·편집 자리에만 PC 안내"
    // given
    setViewportWidth(375)
    mockDashboardApi({ turns: [turn(1)], notifications: [notification(1)], unread: 1 })

    // when
    const { container } = renderRoutes(pageRoutes, '/')

    // then
    await within(card('내 서명 차례')).findByRole('link', { name: /회계 담당/ })
    for (const name of ['진행 중인 인계', '새 알림', '최근 스페이스']) {
      expect(card(name)).toBeInTheDocument()
    }
    expect(container.querySelector('[data-layout]')).toHaveAttribute('data-layout', 'stack')
    expect(screen.queryByText(/PC에서 편집/)).not.toBeInTheDocument()
  })

  it('FE2-19: 받은 초대가 있으면 초대 카드가 나오고 초대 목록으로 연결된다', async () => {
    // 근거: 이슈 #57 사용하는 API "GET /users/me/invitations 받은 초대 알림 카드(수락은 FE-3 화면으로 이동)"
    // given
    mockDashboardApi({
      invitations: [{ id: 4, groupId: 1, groupName: '재무팀', inviterName: '김인계', expiresAt: '2026-12-24T05:00:00Z' }],
    })

    // when
    renderRoutes([...pageRoutes, { path: '/invitations', element: <p>받은 초대 화면</p> }], '/')

    // then
    const region = await screen.findByRole('region', { name: '받은 초대' })
    expect(within(region).getByText(/재무팀/)).toBeInTheDocument()
    expect(within(region).getByRole('link', { name: /초대 확인/ })).toHaveAttribute('href', '/invitations')
  })

  it('FE2-19: 받은 초대가 없으면 초대 카드를 그리지 않는다', async () => {
    // 근거: 이슈 #57 화면 설계 (요약 카드는 4개, 초대는 있을 때만 덧붙인다는 해석)
    // given
    mockDashboardApi()

    // when
    renderRoutes(pageRoutes, '/')
    await within(card('내 서명 차례')).findByText('지금 서명할 차례가 없어요')

    // then
    expect(screen.queryByRole('region', { name: '받은 초대' })).not.toBeInTheDocument()
  })
})

