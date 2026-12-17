import { screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { http, HttpResponse } from 'msw'
import { describe, expect, it } from 'vitest'
import { routes } from '../app/routes'
import { mockOperator, NO_CONTENT, OVERVIEW_URL, overview, record, TRENDS_URL, trends } from '../test/adminApi'
import { renderRoutes } from '../test/render'
import { server } from '../test/server'
import { setViewportWidth } from '../test/viewport'

describe('운영자 화면 틀', () => {
  it('FE9-26: 모바일 폭에서는 "PC에서 이용해 주세요" 안내만 보여 준다', async () => {
    // 근거: 이슈 #64 화면 설계 "PC 전용", docs/intent/프론트-화면-구조.md
    // given
    setViewportWidth(375)
    mockOperator()

    // when
    renderRoutes(routes, '/admin')

    // then: 메뉴도 통계 요청도 없다(등록하지 않은 요청은 테스트가 실패시킨다)
    expect(await screen.findByText('PC에서 이용해 주세요')).toBeInTheDocument()
    expect(screen.queryByRole('navigation', { name: '운영 메뉴' })).not.toBeInTheDocument()
  })

  it('FE9-26: PC 폭에서는 좌측 운영 메뉴에 화면 링크가 모두 있다', async () => {
    // 근거: 이슈 #64 범위 표 (명세에 없는 확인을 더함)
    // given
    mockOperator()
    server.use(
      http.get(OVERVIEW_URL, () => HttpResponse.json(overview())),
      http.get(TRENDS_URL, () => HttpResponse.json(trends())),
    )

    // when
    renderRoutes(routes, '/admin')

    // then
    const nav = await screen.findByRole('navigation', { name: '운영 메뉴' })
    const hrefs = within(nav)
      .getAllByRole('link')
      .map((link) => [link.textContent, link.getAttribute('href')])
    expect(hrefs).toEqual([
      ['통계', '/admin'],
      ['회원', '/admin/users'],
      ['그룹', '/admin/groups'],
      ['인계', '/admin/handovers'],
      ['운영 기록', '/admin/logs'],
      ['운영자 추가', '/admin/operators'],
    ])
  })

  it('FE9-26: 로그아웃하면 운영자 로그인 화면으로 이동한다', async () => {
    // 근거: 이슈 #64 범위 (명세에 없는 동작을 더함: 운영자 화면에서 세션을 끝낼 방법)
    // given
    mockOperator()
    server.use(
      http.get(OVERVIEW_URL, () => HttpResponse.json(overview())),
      http.get(TRENDS_URL, () => HttpResponse.json(trends())),
    )
    const calls = record('post', '*/api/v1/auth/logout', NO_CONTENT)
    const { router } = renderRoutes(routes, '/admin')

    // when
    await userEvent.click(await screen.findByRole('button', { name: '로그아웃' }))

    // then
    expect(await screen.findByRole('heading', { name: '운영자 로그인' })).toBeInTheDocument()
    expect(router.state.location.pathname).toBe('/admin/login')
    expect(calls).toHaveLength(1)
  })
})
