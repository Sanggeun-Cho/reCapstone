import { screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { http, HttpResponse } from 'msw'
import { describe, expect, it } from 'vitest'
import { routes } from '../app/routes'
import { csrfHandler, problem } from '../test/api'
import { renderRoutes } from '../test/render'
import { server } from '../test/server'

const SETUP = '*/api/v1/auth/operator-setup'

async function submit() {
  const user = userEvent.setup()
  await user.type(await screen.findByLabelText('새 비밀번호'), 'operatorpw1')
  await user.type(screen.getByLabelText('새 비밀번호 확인'), 'operatorpw1')
  await user.click(screen.getByRole('button', { name: '비밀번호 설정' }))
}

describe('운영자 최초 비밀번호 설정 화면', () => {
  it('FE1-25: token과 새 비밀번호를 보내고 성공하면 로그인 화면으로 이동한다', async () => {
    // 근거: 이슈 #56 범위 `/operator-setup`, 정책 10.2
    // given
    let body: unknown
    server.use(
      csrfHandler,
      http.post(SETUP, async ({ request }) => {
        body = await request.json()
        return new HttpResponse(null, { status: 204 })
      }),
    )
    const { router } = renderRoutes(routes, '/operator-setup?token=op1')

    // when
    await submit()

    // then
    expect(await screen.findByRole('heading', { name: '로그인' })).toBeInTheDocument()
    expect(router.state.location.pathname).toBe('/login')
    expect(body).toEqual({ token: 'op1', newPassword: 'operatorpw1' })
  })

  it('FE1-25: token이 무효이면(INVALID_TOKEN) 오류를 보여 준다', async () => {
    // 근거: 이슈 #56 범위 `/operator-setup` (명세에 없는 실패 경로를 더함)
    // given
    server.use(csrfHandler, http.post(SETUP, () => problem(400, 'INVALID_TOKEN', '링크 만료')))
    renderRoutes(routes, '/operator-setup?token=bad')

    // when
    await submit()

    // then
    expect(await screen.findByRole('alert')).toHaveTextContent('링크가 유효하지 않거나 만료되었습니다.')
  })
})
