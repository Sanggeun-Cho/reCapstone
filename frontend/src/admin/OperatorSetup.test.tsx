import { screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { describe, expect, it } from 'vitest'
import { routes } from '../app/routes'
import { NO_CONTENT, record } from '../test/adminApi'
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

describe('운영자 최초 비밀번호 설정', () => {
  it('FE9-04: token과 새 비밀번호를 보내고 성공하면 운영자 로그인 화면으로 이동한다', async () => {
    // 근거: 이슈 #64 FE9-04, 정책 10.2
    // given
    server.use(csrfHandler)
    const calls = record('post', SETUP, NO_CONTENT)
    const { router } = renderRoutes(routes, '/admin/operator-setup?token=op1')

    // when
    await submit()

    // then
    expect(await screen.findByRole('heading', { name: '운영자 로그인' })).toBeInTheDocument()
    expect(router.state.location.pathname).toBe('/admin/login')
    expect(calls[0]?.body).toEqual({ token: 'op1', newPassword: 'operatorpw1' })
    expect(screen.getByRole('status')).toHaveTextContent('비밀번호를 정했어요')
  })

  it('FE9-04: token이 무효이면(INVALID_TOKEN) 오류를 보여 주고 이동하지 않는다', async () => {
    // 근거: 이슈 #64 FE9-04
    // given
    server.use(csrfHandler)
    record('post', SETUP, () => problem(400, 'INVALID_TOKEN', '링크 만료'))
    const { router } = renderRoutes(routes, '/admin/operator-setup?token=bad')

    // when
    await submit()

    // then
    expect(await screen.findByRole('alert')).toHaveTextContent('링크가 유효하지 않거나 만료되었습니다.')
    expect(router.state.location.pathname).toBe('/admin/operator-setup')
  })
})
