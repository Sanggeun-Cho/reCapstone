import { screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { http, HttpResponse } from 'msw'
import { describe, expect, it, vi } from 'vitest'
import { csrfHandler, problem } from '../test/api'
import { notification, READ_URL, type NotificationRes } from '../test/dashboardApi'
import { renderRoutes } from '../test/render'
import { server } from '../test/server'
import { NotificationItem } from './NotificationItem'

function renderItem(item: NotificationRes) {
  return renderRoutes(
    [
      { path: '/', element: <NotificationItem notification={item} /> },
      { path: '/groups/:groupId', element: <p>그룹 상세 화면</p> },
      { path: '/spaces/:spaceId', element: <p>스페이스 상세 화면</p> },
      { path: '/handovers/:handoverId', element: <p>인계 상세 화면</p> },
      { path: '/invitations', element: <p>받은 초대 화면</p> },
    ],
    '/',
  )
}

describe('알림 항목', () => {
  it.each([
    ['GROUP', 5, '/groups/5', 'GROUP_RESTORED'],
    ['SPACE', 7, '/spaces/7', 'ASSIGNED'],
    ['HANDOVER', 9, '/handovers/9', 'SIGNATURE_TURN'],
    ['INVITATION', 4, '/invitations', 'INVITED'],
  ] as const)('FE2-08: %s 알림을 누르면 읽음을 호출한 뒤 %s 경로로 이동한다', async (targetType, targetId, path, type) => {
    // 근거: 이슈 #57 화면 설계 "알림 이동 규칙: GROUP→그룹 상세, SPACE→스페이스 상세, HANDOVER→인계 상세, INVITATION→초대 목록", 정책 11.1
    // given
    const calls: string[] = []
    server.use(
      csrfHandler,
      http.post(READ_URL, ({ params }) => {
        calls.push(`read:${String(params.id)}`)
        return new HttpResponse(null, { status: 204 })
      }),
    )
    const { router } = renderItem(notification(31, { type, target: { type: targetType, id: targetId } }))
    router.subscribe((state) => calls.push(`go:${state.location.pathname}`))

    // when
    await userEvent.click(screen.getByRole('button', { name: /알림 문구 31/ }))

    // then: 읽음 호출이 먼저, 이동은 그 뒤
    await waitFor(() => expect(router.state.location.pathname).toBe(path))
    expect(calls).toEqual(['read:31', `go:${path}`])
  })

  it('FE2-08: 이미 읽은 알림은 읽음 호출 없이 바로 이동한다', async () => {
    // 근거: 이슈 #57 화면 설계 "알림은 클릭하면 해당 화면으로 이동" (불필요한 호출을 하지 않는다는 해석)
    // given
    let called = false
    server.use(
      csrfHandler,
      http.post(READ_URL, () => {
        called = true
        return new HttpResponse(null, { status: 204 })
      }),
    )
    const { router } = renderItem(notification(32, { read: true }))

    // when
    await userEvent.click(screen.getByRole('button', { name: /알림 문구 32/ }))

    // then
    await waitFor(() => expect(router.state.location.pathname).toBe('/handovers/9'))
    expect(called).toBe(false)
  })

  it('FE2-17: 볼 수 없게 된 대상(target이 null)의 알림은 읽음만 처리하고 이동하지 않는다', async () => {
    // 근거: openapi 알림 목록 설명 "볼 수 없게 된 그룹·스페이스의 알림은 일반 문구와 target=null", 정책 11.2
    // given
    let called = false
    server.use(
      csrfHandler,
      http.post(READ_URL, () => {
        called = true
        return new HttpResponse(null, { status: 204 })
      }),
    )
    const { router } = renderItem(notification(33, { target: undefined }))

    // when
    await userEvent.click(screen.getByRole('button', { name: /알림 문구 33/ }))

    // then
    await waitFor(() => expect(called).toBe(true))
    expect(router.state.location.pathname).toBe('/')
  })

  it('FE2-10: 읽음 호출이 404 NOTIFICATION_NOT_FOUND이면 오류 없이 목록을 새로고침한다', async () => {
    // 근거: 이슈 #57 테스트 명세 FE2-10, 정책 11.2(알림은 이미 정리되었을 수 있다)
    // given
    server.use(csrfHandler, http.post(READ_URL, () => problem(404, 'NOTIFICATION_NOT_FOUND', '알림을 찾을 수 없습니다.')))
    const { router, client } = renderItem(notification(34))
    const invalidate = vi.spyOn(client, 'invalidateQueries')

    // when
    await userEvent.click(screen.getByRole('button', { name: /알림 문구 34/ }))

    // then
    await waitFor(() => expect(invalidate).toHaveBeenCalledWith(expect.objectContaining({ queryKey: ['notifications'] })))
    expect(screen.queryByRole('alert')).not.toBeInTheDocument()
    expect(router.state.location.pathname).toBe('/')
  })

  it('FE2-10: 읽음 호출이 그 밖의 오류(500)이면 이동하지 않고 오류를 보여 준다', async () => {
    // 근거: 이슈 #57 테스트 명세 FE2-10 (404 외 실패 경로, 명세에 없는 케이스를 더함)
    // given
    server.use(csrfHandler, http.post(READ_URL, () => problem(500, 'INTERNAL_ERROR')))
    const { router } = renderItem(notification(35))

    // when
    await userEvent.click(screen.getByRole('button', { name: /알림 문구 35/ }))

    // then
    expect(await screen.findByRole('alert')).toBeInTheDocument()
    expect(router.state.location.pathname).toBe('/')
  })

  it('FE2-08: 알림 유형을 아이콘과 라벨로 구분하고, 안 읽은 알림은 안 읽음으로 표시한다', () => {
    // 근거: 이슈 #57 화면 설계 "알림 유형(type)별 아이콘", 정책 11.1
    // given / when
    renderItem(notification(36, { type: 'HANDOVER_EXPIRING', read: false }))

    // then
    const item = screen.getByRole('button', { name: /알림 문구 36/ })
    expect(item).toHaveTextContent('안 읽음')
    expect(item.closest('[data-type]')).toHaveAttribute('data-type', 'HANDOVER_EXPIRING')
  })
})
