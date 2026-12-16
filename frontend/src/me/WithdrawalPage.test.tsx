import { screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { http, HttpResponse } from 'msw'
import { describe, expect, it } from 'vitest'
import { routes } from '../app/routes'
import { csrfHandler, ME, problem } from '../test/api'
import { renderRoutes } from '../test/render'
import { server } from '../test/server'

const WITHDRAWAL = '*/api/v1/users/me/withdrawal'

async function openReauth() {
  const user = userEvent.setup()
  await user.click(await screen.findByRole('button', { name: '탈퇴하기' }))
  const dialog = await screen.findByRole('dialog', { name: '본인 확인' })
  await user.type(within(dialog).getByLabelText('비밀번호'), 'password123')
  await user.click(within(dialog).getByRole('button', { name: '탈퇴 확정' }))
  return dialog
}

describe('탈퇴 화면', () => {
  it('FE1-23: 재확인을 입력해 제출하면 탈퇴 뒤 로그인 화면으로 이동한다', async () => {
    // 근거: 이슈 #56 FE1-23, 정책 7.5, 7.8
    // given
    let body: unknown
    server.use(
      csrfHandler,
      http.get('*/api/v1/users/me', () => HttpResponse.json(ME)),
      http.post(WITHDRAWAL, async ({ request }) => {
        body = await request.json()
        return new HttpResponse(null, { status: 204 })
      }),
    )
    const { router } = renderRoutes(routes, '/me/withdrawal')

    // when
    await openReauth()

    // then
    expect(await screen.findByRole('heading', { name: '로그인' })).toBeInTheDocument()
    expect(router.state.location.pathname).toBe('/login')
    expect(body).toEqual({ password: 'password123' })
  })

  it('FE1-23: 탈퇴가 막히면(409 WITHDRAWAL_BLOCKED) 막힌 이유를 안내하고 화면에 남는다', async () => {
    // 근거: 이슈 #56 FE1-23, 정책 7.5 (OWNER 그룹이나 담당 스페이스가 있으면 탈퇴할 수 없다)
    // given
    server.use(
      csrfHandler,
      http.get('*/api/v1/users/me', () => HttpResponse.json(ME)),
      http.post(WITHDRAWAL, () => problem(409, 'WITHDRAWAL_BLOCKED', '탈퇴 불가')),
    )
    const { router } = renderRoutes(routes, '/me/withdrawal')

    // when
    const dialog = await openReauth()

    // then
    expect(await within(dialog).findByRole('alert')).toHaveTextContent(/OWNER인 그룹은 양도/)
    expect(router.state.location.pathname).toBe('/me/withdrawal')
  })

  it('FE1-23: 비밀번호가 틀리면(REAUTH_FAILED) 재확인 창에 오류를 보이고 탈퇴하지 않는다', async () => {
    // 근거: 이슈 #56 화면 설계 "재확인(reauth) ... REAUTH_FAILED" (명세에 없는 실패 경로를 더함)
    // given
    server.use(
      csrfHandler,
      http.get('*/api/v1/users/me', () => HttpResponse.json(ME)),
      http.post(WITHDRAWAL, () => problem(401, 'REAUTH_FAILED', '재확인 실패')),
    )
    const { router } = renderRoutes(routes, '/me/withdrawal')

    // when
    const dialog = await openReauth()

    // then
    expect(await within(dialog).findByRole('alert')).toHaveTextContent('본인 확인에 실패했습니다.')
    expect(router.state.location.pathname).toBe('/me/withdrawal')
  })

  it('FE1-23: 2단계 인증을 켠 사용자는 재확인 창에 인증 코드 칸도 보인다', async () => {
    // 근거: 이슈 #56 화면 설계 "비밀번호 또는 인증 코드를 입력받는 공용 모달" (명세에 없는 분기를 더함)
    // given
    server.use(
      csrfHandler,
      http.get('*/api/v1/users/me', () => HttpResponse.json({ ...ME, twoFactorEnabled: true })),
    )
    const user = userEvent.setup()
    renderRoutes(routes, '/me/withdrawal')

    // when
    await user.click(await screen.findByRole('button', { name: '탈퇴하기' }))

    // then
    const dialog = await screen.findByRole('dialog', { name: '본인 확인' })
    expect(within(dialog).getByLabelText('비밀번호')).toBeInTheDocument()
    expect(within(dialog).getByLabelText('인증 코드')).toBeInTheDocument()
  })
})
