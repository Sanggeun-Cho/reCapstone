import { screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { http, HttpResponse } from 'msw'
import { describe, expect, it } from 'vitest'
import { csrfHandler, problem } from '../test/api'
import {
  NOTIFICATIONS_URL,
  notification,
  READ_ALL_URL,
  READ_URL,
  UNREAD_URL,
  type NotificationRes,
} from '../test/dashboardApi'
import { renderRoutes } from '../test/render'
import { server } from '../test/server'
import { NotificationsPage } from './NotificationsPage'
import { UnreadBadge } from './UnreadBadge'

// 배지와 목록은 헤더와 본문처럼 같은 캐시를 쓴다. 테스트에서도 함께 그린다.
const pageRoutes = [
  {
    path: '/',
    element: (
      <>
        <UnreadBadge />
        <NotificationsPage />
      </>
    ),
  },
]

/** 서버 상태를 흉내 낸다: 목록·안 읽은 수가 읽음 호출에 따라 바뀐다. */
function mockServer(initial: NotificationRes[], pageSize = 20) {
  let all = initial
  const requested: Array<{ cursor: string | null; size: string | null }> = []
  server.use(
    csrfHandler,
    http.get(NOTIFICATIONS_URL, ({ request }) => {
      const params = new URL(request.url).searchParams
      requested.push({ cursor: params.get('cursor'), size: params.get('size') })
      // 커서 = 앞 페이지의 마지막 id. id 내림차순이다.
      const cursor = params.get('cursor')
      const rest = cursor ? all.filter((n) => n.id! < Number(cursor)) : all
      const items = rest.slice(0, pageSize)
      const nextCursor = rest.length > pageSize ? items[items.length - 1]!.id : undefined
      return HttpResponse.json({ items, nextCursor })
    }),
    http.get(UNREAD_URL, () => HttpResponse.json({ count: all.filter((n) => !n.read).length })),
    http.post(READ_URL, ({ params }) => {
      all = all.map((n) => (n.id === Number(params.id) ? { ...n, read: true } : n))
      return new HttpResponse(null, { status: 204 })
    }),
    http.post(READ_ALL_URL, () => {
      all = all.map((n) => ({ ...n, read: true }))
      return new HttpResponse(null, { status: 204 })
    }),
  )
  return requested
}

const itemButton = (message: string) => screen.getByRole('button', { name: new RegExp(message) })

describe('알림 목록', () => {
  it('FE2-09: 안 읽은 알림을 읽음 처리하면 표시가 바뀌고 배지 수가 줄어든다', async () => {
    // 근거: 이슈 #57 테스트 명세 FE2-09, 정책 11.2
    // given
    mockServer([notification(3), notification(2), notification(1, { read: true })])
    const user = userEvent.setup()
    renderRoutes(pageRoutes, '/')
    expect(await screen.findByLabelText('안 읽은 알림 2건')).toBeInTheDocument()
    expect(itemButton('알림 문구 3').closest('[data-read]')).toHaveAttribute('data-read', 'false')

    // when: 이동 없이 읽음으로만 표시한다
    await user.click(within(itemButton('알림 문구 3').closest('li')!).getByRole('button', { name: '읽음으로 표시' }))

    // then
    await waitFor(() => expect(itemButton('알림 문구 3').closest('[data-read]')).toHaveAttribute('data-read', 'true'))
    expect(await screen.findByLabelText('안 읽은 알림 1건')).toBeInTheDocument()
  })

  it('FE2-11: 모두 읽음을 누르면 전부 읽음이 되고 배지가 사라진다', async () => {
    // 근거: 이슈 #57 테스트 명세 FE2-11, 정책 11.2
    // given
    mockServer([notification(3), notification(2), notification(1)])
    const user = userEvent.setup()
    const { container } = renderRoutes(pageRoutes, '/')
    await screen.findByLabelText('안 읽은 알림 3건')

    // when
    await user.click(screen.getByRole('button', { name: '모두 읽음' }))

    // then
    await waitFor(() => expect(container.querySelectorAll('[data-read="false"]')).toHaveLength(0))
    expect(container.querySelectorAll('[data-read="true"]')).toHaveLength(3)
    await waitFor(() => expect(screen.queryByLabelText(/안 읽은 알림/)).not.toBeInTheDocument())
  })

  it('FE2-11: 안 읽은 알림이 없으면 모두 읽음 버튼이 비활성이다', async () => {
    // 근거: 이슈 #57 화면 설계 (불필요한 호출 방지, 명세에 없는 경계 케이스를 더함)
    // given
    mockServer([notification(1, { read: true })])

    // when
    renderRoutes(pageRoutes, '/')

    // then
    await screen.findByRole('button', { name: /알림 문구 1/ })
    expect(screen.getByRole('button', { name: '모두 읽음' })).toBeDisabled()
  })

  it('FE2-12: 다음 커서가 있으면 더 보기로 다음 페이지가 이어서 붙고, 끝나면 버튼이 사라진다', async () => {
    // 근거: 이슈 #57 테스트 명세 FE2-12, 정책 4.3(커서 페이징)
    // given: 한 페이지 2건씩, 모두 5건
    const requested = mockServer(
      [5, 4, 3, 2, 1].map((id) => notification(id)),
      2,
    )
    const user = userEvent.setup()
    renderRoutes(pageRoutes, '/')
    expect(await screen.findAllByRole('listitem')).toHaveLength(2)

    // when
    await user.click(screen.getByRole('button', { name: '더 보기' }))

    // then: 앞 페이지는 그대로 두고 뒤에 붙는다
    await waitFor(() => expect(screen.getAllByRole('listitem')).toHaveLength(4))
    expect(requested[0]).toEqual({ cursor: null, size: '20' })
    expect(requested[1]).toEqual({ cursor: '4', size: '20' })
    expect(screen.getAllByRole('listitem')[0]).toHaveTextContent('알림 문구 5')

    // when: 마지막 페이지까지
    await user.click(screen.getByRole('button', { name: '더 보기' }))

    // then
    await waitFor(() => expect(screen.getAllByRole('listitem')).toHaveLength(5))
    expect(screen.queryByRole('button', { name: '더 보기' })).not.toBeInTheDocument()
  })

  it('FE2-13: 알림이 없으면 빈 상태 안내가 나온다', async () => {
    // 근거: 이슈 #57 테스트 명세 FE2-13
    // given
    mockServer([])

    // when
    renderRoutes(pageRoutes, '/')

    // then
    expect(await screen.findByText('아직 받은 알림이 없어요')).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: '더 보기' })).not.toBeInTheDocument()
  })

  it('FE2-13: 목록 조회가 실패하면 오류와 다시 시도를 보여 준다', async () => {
    // 근거: 이슈 #57 화면 설계 (공용 QueryState 규약, 명세에 없는 실패 경로를 더함)
    // given
    server.use(
      http.get(NOTIFICATIONS_URL, () => problem(500, 'INTERNAL_ERROR')),
      http.get(UNREAD_URL, () => HttpResponse.json({ count: 0 })),
    )

    // when
    renderRoutes(pageRoutes, '/')

    // then
    expect(await screen.findByRole('alert')).toBeInTheDocument()
    expect(screen.getByRole('button', { name: '다시 시도' })).toBeInTheDocument()
  })
})
