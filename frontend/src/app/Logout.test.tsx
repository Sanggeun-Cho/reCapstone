import { screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { http, HttpResponse } from 'msw'
import { describe, expect, it } from 'vitest'
import { csrfHandler, ME } from '../test/api'
import { renderRoutes } from '../test/render'
import { server } from '../test/server'
import { meQueryKey } from './auth'
import { routes } from './routes'

describe('로그아웃', () => {
  it('FE1-13: 내 메뉴에서 로그아웃하면 호출 뒤 /login으로 이동하고 캐시를 비운다', async () => {
    // 근거: 이슈 #56 FE1-13, 정책 7.4
    // given
    let called = 0
    server.use(
      csrfHandler,
      http.get('*/api/v1/users/me', () => HttpResponse.json(ME)),
      http.post('*/api/v1/auth/logout', () => {
        called += 1
        return new HttpResponse(null, { status: 204 })
      }),
    )
    const user = userEvent.setup()
    const { router, client } = renderRoutes(routes, '/')
    await user.click(await screen.findByRole('button', { name: /조상근/ }))

    // when
    await user.click(screen.getByRole('button', { name: '로그아웃' }))

    // then
    expect(await screen.findByRole('heading', { name: '로그인' })).toBeInTheDocument()
    expect(router.state.location.pathname).toBe('/login')
    expect(called).toBe(1)
    expect(client.getQueryData(meQueryKey)).toBeUndefined()
  })
})
