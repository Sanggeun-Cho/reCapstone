import { screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { http, HttpResponse } from 'msw'
import { describe, expect, it } from 'vitest'
import { csrfHandler, problem } from '../test/api'
import { NOTIFICATIONS_URL, notification, READ_ALL_URL, UNREAD_URL } from '../test/dashboardApi'
import { renderRoutes } from '../test/render'
import { server } from '../test/server'
import { NotificationsPage } from './NotificationsPage'

describe('알림 목록: 안 읽은 수 조회가 실패했을 때', () => {
  it('FE2-11: 안 읽은 수 조회가 실패해도 목록에 안 읽은 알림이 있으면 모두 읽음을 쓸 수 있다', async () => {
    // 근거: claude-review R1(PR #70), 이슈 #57 흐름 5 — 배지용 조회 하나가 실패해도 목록으로 판단한다
    // given
    let readAll = 0
    server.use(
      csrfHandler,
      http.get(NOTIFICATIONS_URL, () => HttpResponse.json({ items: [notification(2), notification(1, { read: true })] })),
      http.get(UNREAD_URL, () => problem(500, 'INTERNAL_ERROR')),
      http.post(READ_ALL_URL, () => {
        readAll += 1
        return new HttpResponse(null, { status: 204 })
      }),
    )
    renderRoutes([{ path: '/', element: <NotificationsPage /> }], '/')
    await screen.findByRole('button', { name: /알림 문구 2/ })

    // then
    const button = screen.getByRole('button', { name: '모두 읽음' })
    await waitFor(() => expect(button).toBeEnabled(), { timeout: 5000 })

    // when
    await userEvent.click(button)

    // then
    await waitFor(() => expect(readAll).toBe(1), { timeout: 5000 })
  })

  it('FE2-11: 안 읽은 수 조회가 실패하고 목록도 모두 읽은 상태이면 모두 읽음은 비활성이다', async () => {
    // 근거: claude-review R1(PR #70) — 기존 "안 읽은 알림이 없으면 비활성" 단정을 조회 실패에서도 유지
    // given
    server.use(
      http.get(NOTIFICATIONS_URL, () => HttpResponse.json({ items: [notification(1, { read: true })] })),
      http.get(UNREAD_URL, () => problem(500, 'INTERNAL_ERROR')),
    )

    // when
    renderRoutes([{ path: '/', element: <NotificationsPage /> }], '/')

    // then
    await screen.findByRole('button', { name: /알림 문구 1/ })
    expect(screen.getByRole('button', { name: '모두 읽음' })).toBeDisabled()
  })
})
