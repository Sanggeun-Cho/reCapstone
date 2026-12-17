import { screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { http, HttpResponse } from 'msw'
import { describe, expect, it } from 'vitest'
import { routes } from '../app/routes'
import { csrfHandler, problem } from '../test/api'
import { renderRoutes } from '../test/render'
import { server } from '../test/server'

const CONFIRM = '*/api/v1/auth/password-reset/confirm'

async function submit(password = 'newpassword1', confirm = password) {
  const user = userEvent.setup()
  await user.type(await screen.findByLabelText('새 비밀번호'), password)
  await user.type(screen.getByLabelText('새 비밀번호 확인'), confirm)
  await user.click(screen.getByRole('button', { name: '비밀번호 바꾸기' }))
}

describe('비밀번호 재설정 확인 화면', () => {
  it('FE1-15: 새 비밀번호를 제출하면 성공 뒤 로그인 화면으로 이동한다', async () => {
    // 근거: 이슈 #56 FE1-15, 정책 7.6
    // given
    let body: unknown
    server.use(
      csrfHandler,
      http.post(CONFIRM, async ({ request }) => {
        body = await request.json()
        return new HttpResponse(null, { status: 204 })
      }),
    )
    const { router } = renderRoutes(routes, '/password-reset/confirm?token=t1')

    // when
    await submit()

    // then
    expect(await screen.findByRole('heading', { name: '로그인' })).toBeInTheDocument()
    expect(router.state.location.pathname).toBe('/login')
    expect(screen.getByRole('status')).toHaveTextContent('비밀번호를 바꿨어요')
    expect(body).toEqual({ token: 't1', newPassword: 'newpassword1' })
  })

  it('FE1-15: token이 무효이면(INVALID_TOKEN) 오류와 재설정 메일 다시 받기 링크를 보여 준다', async () => {
    // 근거: 이슈 #56 FE1-15
    // given
    server.use(csrfHandler, http.post(CONFIRM, () => problem(400, 'INVALID_TOKEN', '링크 만료')))
    renderRoutes(routes, '/password-reset/confirm?token=bad')

    // when
    await submit()

    // then
    expect(await screen.findByRole('alert')).toHaveTextContent('링크가 유효하지 않거나 만료되었습니다.')
    expect(screen.getByRole('link', { name: '재설정 메일 다시 받기' })).toHaveAttribute('href', '/password-reset')
  })

  it('FE1-15: 메일 링크 경로(/reset-password)로 들어와도 같은 화면이 열리고 token을 쓴다', async () => {
    // 근거: 이슈 #56 "확인 필요" 해소 — 백엔드 재설정 메일은 /reset-password?token= 으로 링크한다 (AuthMailSender)
    // given
    let body: unknown
    server.use(
      csrfHandler,
      http.post(CONFIRM, async ({ request }) => {
        body = await request.json()
        return new HttpResponse(null, { status: 204 })
      }),
    )
    renderRoutes(routes, '/reset-password?token=mail1')

    // when
    await submit()

    // then
    expect(await screen.findByRole('heading', { name: '로그인' })).toBeInTheDocument()
    expect(body).toEqual({ token: 'mail1', newPassword: 'newpassword1' })
  })

  it('FE1-15: 새 비밀번호 확인 칸이 다르면 서버에 보내지 않고 안내한다', async () => {
    // 근거: 이슈 #56 FE1-15 (입력 실수 방지, 명세에 없는 경계를 더함). 서버 호출 핸들러가 없어 호출되면 테스트가 실패한다
    // given
    renderRoutes(routes, '/password-reset/confirm?token=t1')

    // when
    await submit('newpassword1', 'different123')

    // then
    expect(await screen.findByLabelText('새 비밀번호 확인')).toHaveAccessibleDescription('비밀번호가 서로 달라요.')
  })
})
