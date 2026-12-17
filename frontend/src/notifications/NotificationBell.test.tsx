import { screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { http, HttpResponse } from 'msw'
import { describe, expect, it } from 'vitest'
import { AppShell } from '../app/AppShell'
import { ME } from '../test/api'
import { mockDashboardApi, notification } from '../test/dashboardApi'
import { renderRoutes } from '../test/render'
import { server } from '../test/server'

const shellRoutes = [{ element: <AppShell />, children: [{ index: true, element: <p>본문</p> }] }]

function setup() {
  mockDashboardApi({ notifications: [notification(1)], unread: 1 })
  server.use(http.get('*/api/v1/users/me', () => HttpResponse.json(ME)))
  return renderRoutes(shellRoutes, '/')
}

describe('헤더 알림 드롭다운 포커스', () => {
  it('FE2-16: 드롭다운을 열면 포커스가 드롭다운 안으로 옮겨진다', async () => {
    // 근거: claude-review R2(PR #70), 이슈 #57 범위 "최근 알림 드롭다운" — 키보드 사용자가 열린 목록으로 들어갈 수 있어야 한다
    // given
    setup()
    const user = userEvent.setup()

    // when
    await user.click(await screen.findByRole('button', { name: /알림/ }))

    // then
    const dialog = await screen.findByRole('dialog', { name: '최근 알림' })
    await waitFor(() => expect(dialog).toContainElement(document.activeElement as HTMLElement))
  })

  it('FE2-16: Esc로 닫으면 포커스가 알림 버튼으로 돌아온다', async () => {
    // 근거: claude-review R2(PR #70)
    // given
    setup()
    const user = userEvent.setup()
    const bell = await screen.findByRole('button', { name: /알림/ })
    await user.click(bell)
    await screen.findByRole('dialog', { name: '최근 알림' })

    // when
    await user.keyboard('{Escape}')

    // then
    expect(screen.queryByRole('dialog', { name: '최근 알림' })).not.toBeInTheDocument()
    expect(bell).toHaveFocus()
  })
})
