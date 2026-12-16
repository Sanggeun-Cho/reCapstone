import { screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { http, HttpResponse } from 'msw'
import { describe, expect, it } from 'vitest'
import { renderRoutes } from '../test/render'
import { server } from '../test/server'
import { setViewportWidth } from '../test/viewport'
import { routes } from './routes'

const ME = '*/api/v1/users/me'
const me = { id: 1, email: 'user@example.com', name: '김인계', role: 'USER', twoFactorEnabled: false }

describe('앱 틀', () => {
  it('FE0-09: /users/me가 200이면 헤더·사이드바와 본문이 보인다', async () => {
    // 근거: 이슈 #55 화면 설계 "헤더: 로고, 안 읽은 알림 자리, 내 메뉴 자리. 사이드바: 대시보드, 그룹, 알림 자리"
    // given
    server.use(http.get(ME, () => HttpResponse.json(me)))

    // when
    renderRoutes(routes, '/')

    // then
    const header = await screen.findByRole('banner')
    expect(within(header).getByText('인계점')).toBeInTheDocument()
    const nav = screen.getByRole('navigation', { name: '주 메뉴' })
    expect(within(nav).getByRole('link', { name: '대시보드' })).toHaveAttribute('href', '/')
    expect(within(nav).getByRole('link', { name: '그룹' })).toHaveAttribute('href', '/groups')
    expect(within(nav).getByRole('link', { name: '알림' })).toBeInTheDocument()
    expect(within(screen.getByRole('main')).getByRole('heading', { name: '대시보드' })).toBeInTheDocument()
  })

  it('FE0-12: 모바일 폭이면 사이드바가 접히고 햄버거 버튼으로 연다', async () => {
    // 근거: 이슈 #55 화면 설계 "모바일(폭 768px 미만): 사이드바는 햄버거 메뉴"
    // given
    setViewportWidth(375)
    server.use(http.get(ME, () => HttpResponse.json(me)))

    // when
    renderRoutes(routes, '/')
    const menuButton = await screen.findByRole('button', { name: '메뉴 열기' })

    // then: 처음에는 접혀 있다
    expect(screen.queryByRole('navigation', { name: '주 메뉴' })).not.toBeInTheDocument()
    expect(menuButton).toHaveAttribute('aria-expanded', 'false')

    // when: 햄버거 버튼을 누르면
    await userEvent.click(menuButton)

    // then: 사이드바가 열린다
    expect(screen.getByRole('navigation', { name: '주 메뉴' })).toBeInTheDocument()
    expect(screen.getByRole('button', { name: '메뉴 닫기' })).toHaveAttribute('aria-expanded', 'true')
  })

  it('FE0-12: PC 폭에서는 햄버거 버튼 없이 사이드바가 펼쳐져 있다', async () => {
    // 근거: 이슈 #55 화면 설계 (모바일과 대비되는 PC 기본 상태, 명세에 없는 확인을 더함)
    // given
    setViewportWidth(1280)
    server.use(http.get(ME, () => HttpResponse.json(me)))

    // when
    renderRoutes(routes, '/')

    // then
    expect(await screen.findByRole('navigation', { name: '주 메뉴' })).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: '메뉴 열기' })).not.toBeInTheDocument()
  })
})
