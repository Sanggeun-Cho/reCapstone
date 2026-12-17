import { screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { http, HttpResponse } from 'msw'
import { describe, expect, it } from 'vitest'
import { routes } from '../app/routes'
import { csrfHandler, problem } from '../test/api'
import { renderRoutes } from '../test/render'
import { server } from '../test/server'

const SIGNUP = '*/api/v1/users'

async function fillAndSubmit() {
  const user = userEvent.setup()
  await user.type(await screen.findByLabelText('이름'), '조상근')
  await user.type(screen.getByLabelText('이메일'), 'sangeun@example.com')
  await user.type(screen.getByLabelText('비밀번호'), 'password123')
  await user.type(screen.getByLabelText('업무 전화번호'), '010-1234-5678')
  await user.click(screen.getByRole('button', { name: '가입하기' }))
}

describe('가입 화면', () => {
  it('FE1-01: 유효한 값을 제출하면 POST /users를 호출하고 인증 메일 안내를 보여 준다', async () => {
    // 근거: 이슈 #56 FE1-01, 정책 7.1
    // given
    let body: unknown
    server.use(
      csrfHandler,
      http.post(SIGNUP, async ({ request }) => {
        body = await request.json()
        return HttpResponse.json(
          { id: 1, email: 'sangeun@example.com', name: '조상근', status: 'PENDING', workPhone: '010-1234-5678' },
          { status: 201 },
        )
      }),
    )
    renderRoutes(routes, '/signup')

    // when
    await fillAndSubmit()

    // then
    expect(await screen.findByText(/인증 메일을 보냈어요/)).toBeInTheDocument()
    expect(body).toEqual({ email: 'sangeun@example.com', name: '조상근', password: 'password123', workPhone: '010-1234-5678' })
  })

  it('FE1-02: 서버가 400과 필드 오류를 주면 오류가 각 입력 아래에 나온다', async () => {
    // 근거: 이슈 #56 FE1-02, 화면 설계 "입력 오류는 필드 아래에 errors[].field/message로"
    // given
    server.use(
      csrfHandler,
      http.post(SIGNUP, () =>
        problem(400, 'INVALID_INPUT', '입력 오류', {
          errors: [
            { field: 'email', message: '이메일 형식이 올바르지 않습니다.' },
            { field: 'password', message: '비밀번호는 8자 이상이어야 합니다.' },
          ],
        }),
      ),
    )
    renderRoutes(routes, '/signup')

    // when
    await fillAndSubmit()

    // then
    const email = await screen.findByLabelText('이메일')
    expect(email).toBeInvalid()
    expect(email).toHaveAccessibleDescription('이메일 형식이 올바르지 않습니다.')
    const password = screen.getByLabelText('비밀번호')
    expect(password).toBeInvalid()
    expect(password).toHaveAccessibleDescription('비밀번호는 8자 이상이어야 합니다.')
  })

  it('FE1-03: 409 EMAIL_DUPLICATED이면 이메일 칸에 중복 안내가 나온다', async () => {
    // 근거: 이슈 #56 FE1-03, 정책 7.1
    // given
    server.use(csrfHandler, http.post(SIGNUP, () => problem(409, 'EMAIL_DUPLICATED', '이미 가입된 이메일')))
    renderRoutes(routes, '/signup')

    // when
    await fillAndSubmit()

    // then
    const email = await screen.findByLabelText('이메일')
    expect(email).toBeInvalid()
    expect(email).toHaveAccessibleDescription(/이미 가입된 이메일/)
  })

  it('FE1-04: 409 EMAIL_PENDING_VERIFICATION이면 인증 메일 다시 받기 링크가 보인다', async () => {
    // 근거: 이슈 #56 FE1-04, 정책 7.1
    // given
    server.use(csrfHandler, http.post(SIGNUP, () => problem(409, 'EMAIL_PENDING_VERIFICATION', '인증 대기')))
    renderRoutes(routes, '/signup')

    // when
    await fillAndSubmit()

    // then
    const link = await screen.findByRole('link', { name: '인증 메일 다시 받기' })
    expect(link).toHaveAttribute('href', '/verify-email')
  })
})
