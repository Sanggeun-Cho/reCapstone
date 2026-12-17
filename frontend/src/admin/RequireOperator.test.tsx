import { screen } from '@testing-library/react'
import { http, HttpResponse } from 'msw'
import { describe, expect, it } from 'vitest'
import { routes } from '../app/routes'
import { mockOperator, OVERVIEW_URL, overview, TRENDS_URL, trends } from '../test/adminApi'
import { problem } from '../test/api'
import { renderRoutes } from '../test/render'
import { server } from '../test/server'

describe('운영자 접근 제한', () => {
  it('FE9-01: 일반 사용자 계정이 /admin에 들어오면 접근 불가 안내와 로그인 화면 이동 링크를 보여 준다', async () => {
    // 근거: 이슈 #64 FE9-01, 정책 10.1
    // given: 일반 사용자 계정(role USER)으로 로그인한 상태
    mockOperator({ role: 'USER' })

    // when
    renderRoutes(routes, '/admin')

    // then
    expect(await screen.findByRole('alert')).toHaveTextContent('접근할 수 없')
    expect(screen.getByRole('link', { name: '로그인 화면' })).toHaveAttribute('href', '/admin/login')
    expect(screen.queryByRole('navigation', { name: '운영 메뉴' })).not.toBeInTheDocument()
  })

  it('FE9-01: 로그인하지 않았으면(401) 운영자 로그인 화면으로 보낸다', async () => {
    // 근거: 이슈 #64 범위 `/admin/login` (명세에 없는 실패 경로를 더함)
    // given
    server.use(http.get('*/api/v1/users/me', () => problem(401, 'UNAUTHENTICATED', '로그인 필요')))

    // when
    const { router } = renderRoutes(routes, '/admin/users')

    // then
    expect(await screen.findByRole('heading', { name: '운영자 로그인' })).toBeInTheDocument()
    expect(router.state.location.pathname).toBe('/admin/login')
  })

  it('FE9-01: 운영자가 2단계 인증을 등록하지 않았으면 등록 안내와 설정 링크를 보여 준다', async () => {
    // 근거: 이슈 #64 화면 설계 `OPERATOR_TWO_FACTOR_REQUIRED`(2FA 등록 안내), 정책 10.2 (명세에 없는 실패 경로를 더함)
    // given
    mockOperator({ twoFactorEnabled: false })
    server.use(
      http.get(OVERVIEW_URL, () => HttpResponse.json(overview())),
      http.get(TRENDS_URL, () => HttpResponse.json(trends())),
    )

    // when
    renderRoutes(routes, '/admin')

    // then
    expect(await screen.findByRole('alert')).toHaveTextContent('2단계 인증을 먼저 등록')
    expect(screen.getByRole('link', { name: '2단계 인증 등록' })).toHaveAttribute('href', '/me/security')
  })
})
