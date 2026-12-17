import { screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { http, HttpResponse } from 'msw'
import { describe, expect, it } from 'vitest'
import { csrfHandler, problem } from '../test/api'
import { renderWithQuery } from '../test/render'
import { server } from '../test/server'
import { PasswordChange } from './PasswordChange'

const PASSWORD = '*/api/v1/users/me/password'

async function submit(current = 'oldpassword1') {
  const user = userEvent.setup()
  await user.type(screen.getByLabelText('현재 비밀번호'), current)
  await user.type(screen.getByLabelText('새 비밀번호'), 'newpassword1')
  await user.click(screen.getByRole('button', { name: '비밀번호 바꾸기' }))
}

describe('비밀번호 변경', () => {
  it('FE1-21: 현재 비밀번호가 틀리면(CURRENT_PASSWORD_MISMATCH) 해당 칸에 문구를 보인다', async () => {
    // 근거: 이슈 #56 FE1-21, 정책 7.6
    // given
    server.use(csrfHandler, http.put(PASSWORD, () => problem(400, 'CURRENT_PASSWORD_MISMATCH', '현재 비밀번호 불일치')))
    renderWithQuery(<PasswordChange />)

    // when
    await submit('wrongpassword')

    // then
    const current = await screen.findByLabelText('현재 비밀번호')
    expect(current).toBeInvalid()
    expect(current).toHaveAccessibleDescription('현재 비밀번호가 올바르지 않습니다.')
  })

  it('FE1-21: 바꾸기에 성공하면 완료를 알리고 입력 칸을 비운다', async () => {
    // 근거: 이슈 #56 FE1-21, 정책 7.6 (현재 기기를 뺀 세션은 서버가 종료한다)
    // given
    let body: unknown
    server.use(
      csrfHandler,
      http.put(PASSWORD, async ({ request }) => {
        body = await request.json()
        return new HttpResponse(null, { status: 204 })
      }),
    )
    renderWithQuery(<PasswordChange />)

    // when
    await submit()

    // then
    expect(await screen.findByText('비밀번호를 바꿨어요')).toBeInTheDocument()
    expect(screen.getByLabelText('현재 비밀번호')).toHaveValue('')
    expect(screen.getByLabelText('새 비밀번호')).toHaveValue('')
    expect(body).toEqual({ currentPassword: 'oldpassword1', newPassword: 'newpassword1' })
  })

  it('FE1-21: 새 비밀번호가 규칙에 맞지 않으면(400 필드 오류) 새 비밀번호 칸에 문구를 보인다', async () => {
    // 근거: 이슈 #56 FE1-21, 화면 설계 "입력 오류는 필드 아래에" (명세에 없는 실패 경로를 더함)
    // given
    server.use(
      csrfHandler,
      http.put(PASSWORD, () =>
        problem(400, 'INVALID_INPUT', '입력 오류', { errors: [{ field: 'newPassword', message: '비밀번호는 8자 이상이어야 합니다.' }] }),
      ),
    )
    renderWithQuery(<PasswordChange />)

    // when
    await submit()

    // then
    expect(await screen.findByLabelText('새 비밀번호')).toHaveAccessibleDescription('비밀번호는 8자 이상이어야 합니다.')
  })
})
