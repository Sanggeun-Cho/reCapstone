import { screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { http, HttpResponse } from 'msw'
import { describe, expect, it } from 'vitest'
import { AppShell } from '../app/AppShell'
import { ME } from '../test/api'
import { mockDashboardApi, notification, UNREAD_URL } from '../test/dashboardApi'
import { renderRoutes } from '../test/render'
import { server } from '../test/server'
import { UnreadBadge } from './UnreadBadge'

function mockUnread(count: number) {
  server.use(http.get(UNREAD_URL, () => HttpResponse.json({ count })))
}

const shellRoutes = [
  {
    element: <AppShell />,
    children: [
      { index: true, element: <p>본문</p> },
      { path: '/notifications', element: <p>알림 화면</p> },
    ],
  },
]

describe('안 읽은 알림 배지', () => {
  it('FE2-07: 안 읽은 수가 3이면 배지에 3이 보이고 스크린 리더에도 읽힌다', async () => {
    // 근거: 이슈 #57 테스트 명세 FE2-07, 정책 11.2
    // given
    mockUnread(3)

    // when
    renderRoutes([{ path: '/', element: <UnreadBadge /> }], '/')

    // then
    const badge = await screen.findByLabelText('안 읽은 알림 3건')
    expect(badge).toHaveTextContent('3')
  })

  it('FE2-07: 안 읽은 수가 0이면 배지가 없다', async () => {
    // 근거: 이슈 #57 테스트 명세 FE2-07
    // given
    let called = false
    server.use(
      http.get(UNREAD_URL, () => {
        called = true
        return HttpResponse.json({ count: 0 })
      }),
    )

    // when
    const { container } = renderRoutes([{ path: '/', element: <UnreadBadge /> }], '/')
    await new Promise((resolve) => setTimeout(resolve, 50))

    // then
    expect(called).toBe(true)
    expect(container.querySelector('[aria-label^="안 읽은 알림"]')).toBeNull()
    expect(container).toHaveTextContent('')
  })

  it('FE2-07: 100건 이상이면 99+로 줄여 보인다', async () => {
    // 근거: 이슈 #57 화면 설계 "안 읽은 알림 수 배지" (경계값, 명세에 없는 케이스를 더함)
    // given
    mockUnread(250)

    // when
    renderRoutes([{ path: '/', element: <UnreadBadge /> }], '/')

    // then
    expect(await screen.findByText('99+')).toBeInTheDocument()
  })

  it('FE2-07: 조회가 실패해도 화면을 막지 않고 배지만 숨긴다', async () => {
    // 근거: 이슈 #57 화면 설계 (헤더 공용 배지는 부가 정보, 명세에 없는 실패 경로를 더함)
    // given
    server.use(http.get(UNREAD_URL, () => HttpResponse.json({ code: 'INTERNAL_ERROR' }, { status: 500 })))

    // when
    const { container } = renderRoutes([{ path: '/', element: <UnreadBadge /> }], '/')
    await new Promise((resolve) => setTimeout(resolve, 50))

    // then
    expect(screen.queryByRole('alert')).not.toBeInTheDocument()
    expect(container).toHaveTextContent('')
  })

  it('FE2-07: 헤더의 알림 버튼에 안 읽은 수 배지가 붙는다', async () => {
    // 근거: 이슈 #57 범위 "헤더: 안 읽은 알림 수 배지(공용)"
    // given
    mockDashboardApi({ unread: 3 })
    server.use(http.get('*/api/v1/users/me', () => HttpResponse.json(ME)))

    // when
    renderRoutes(shellRoutes, '/')

    // then
    const header = await screen.findByRole('banner')
    expect(await within(header).findByLabelText('안 읽은 알림 3건')).toHaveTextContent('3')
  })

  it('FE2-16: 헤더의 알림 버튼을 누르면 최근 알림 5건과 "알림 모두 보기" 링크가 있는 드롭다운이 열린다', async () => {
    // 근거: 이슈 #57 범위 "헤더: 최근 알림 드롭다운"
    // given
    const items = [1, 2, 3, 4, 5].map((id) => notification(id))
    let size: string | null = null
    mockDashboardApi({ unread: 5 })
    server.use(
      http.get('*/api/v1/users/me', () => HttpResponse.json(ME)),
      http.get('*/api/v1/notifications', ({ request }) => {
        size = new URL(request.url).searchParams.get('size')
        return HttpResponse.json({ items })
      }),
    )
    const user = userEvent.setup()
    const { router } = renderRoutes(shellRoutes, '/')

    // when
    await user.click(await screen.findByRole('button', { name: /알림/ }))

    // then
    const menu = await screen.findByRole('dialog', { name: '최근 알림' })
    expect(await within(menu).findAllByRole('button', { name: /알림 문구/ })).toHaveLength(5)
    expect(size).toBe('5')

    // when
    await user.click(within(menu).getByRole('link', { name: '알림 모두 보기' }))

    // then
    expect(router.state.location.pathname).toBe('/notifications')
    expect(screen.queryByRole('dialog', { name: '최근 알림' })).not.toBeInTheDocument()
  })

  it('FE2-16: 드롭다운은 Escape로 닫힌다', async () => {
    // 근거: 이슈 #57 범위 "헤더: 최근 알림 드롭다운" (키보드 접근성, 명세에 없는 케이스를 더함)
    // given
    mockDashboardApi()
    server.use(http.get('*/api/v1/users/me', () => HttpResponse.json(ME)))
    const user = userEvent.setup()
    renderRoutes(shellRoutes, '/')
    await user.click(await screen.findByRole('button', { name: /알림/ }))
    await screen.findByRole('dialog', { name: '최근 알림' })

    // when
    await user.keyboard('{Escape}')

    // then
    expect(screen.queryByRole('dialog', { name: '최근 알림' })).not.toBeInTheDocument()
  })
})
