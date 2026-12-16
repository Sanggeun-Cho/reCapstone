import { screen } from '@testing-library/react'
import { http, HttpResponse } from 'msw'
import { describe, expect, it } from 'vitest'
import { renderRoutes } from '../test/render'
import { server } from '../test/server'
import { routes } from './routes'

const ME = '*/api/v1/users/me'

function problem(status: number, code: string, detail: string) {
  return HttpResponse.json(
    { type: 'about:blank', title: 'Error', status, code, detail },
    { status, headers: { 'Content-Type': 'application/problem+json' } },
  )
}

describe('인증 보호 경로', () => {
  it('FE0-08: /users/me가 401이면 보호 경로에서 /login으로 이동한다', async () => {
    // 근거: 이슈 #55 범위 "인증이 필요한 경로 보호(401이면 /login으로)"
    // given
    server.use(http.get(ME, () => problem(401, 'UNAUTHENTICATED', '로그인이 필요합니다.')))

    // when
    const { router } = renderRoutes(routes, '/groups')

    // then
    expect(await screen.findByRole('heading', { name: '로그인' })).toBeInTheDocument()
    expect(router.state.location.pathname).toBe('/login')
    expect(screen.queryByRole('navigation', { name: '주 메뉴' })).not.toBeInTheDocument()
  })

  it('FE0-08: 401이 아닌 오류(500)는 /login으로 보내지 않고 오류와 "다시 시도"를 보여 준다', async () => {
    // 근거: 이슈 #55 범위 "401이면 /login으로" (서버 장애를 로그아웃으로 오해하지 않게, 명세에 없는 실패 경로를 더함)
    // given
    server.use(http.get(ME, () => problem(500, 'INTERNAL_ERROR', '요청을 처리하지 못했습니다.')))

    // when
    const { router } = renderRoutes(routes, '/groups')

    // then
    expect(await screen.findByRole('alert')).toBeInTheDocument()
    expect(screen.getByRole('button', { name: '다시 시도' })).toBeInTheDocument()
    expect(router.state.location.pathname).toBe('/groups')
  })

  it('401로 /login에 보낼 때 원래 가려던 경로를 state.from에 담는다', async () => {
    // 근거: 이슈 #55 범위 "401이면 /login으로" (로그인 뒤 돌아갈 곳, FE-1이 씀. Gemini PR 리뷰에서 더함)
    // given
    server.use(http.get(ME, () => problem(401, 'UNAUTHENTICATED', '로그인이 필요합니다.')))

    // when
    const { router } = renderRoutes(routes, '/spaces/7?tab=files')
    await screen.findByRole('heading', { name: '로그인' })

    // then
    expect(router.state.location.state).toEqual({ from: '/spaces/7?tab=files' })
  })
})
