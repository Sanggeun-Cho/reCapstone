import { screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { http, HttpResponse } from 'msw'
import { describe, expect, it } from 'vitest'
import { routes } from '../app/routes'
import { csrfHandler } from '../test/api'
import { renderRoutes } from '../test/render'
import { server } from '../test/server'

describe('비밀번호 재설정 요청 화면', () => {
  it('FE1-14: 이메일을 제출하면 가입 여부와 무관하게 같은 안내를 보여 준다', async () => {
    // 근거: 이슈 #56 FE1-14, 정책 7.6 (가입 여부가 드러나지 않도록 항상 202)
    // given
    const bodies: unknown[] = []
    server.use(
      csrfHandler,
      http.post('*/api/v1/auth/password-reset', async ({ request }) => {
        bodies.push(await request.json())
        return new HttpResponse(null, { status: 202 })
      }),
    )
    const user = userEvent.setup()

    // when: 가입했는지 알 수 없는 두 이메일로 각각 요청한다
    const first = renderRoutes(routes, '/password-reset')
    await user.type(await screen.findByLabelText('이메일'), 'a@example.com')
    await user.click(screen.getByRole('button', { name: '재설정 메일 받기' }))
    const firstNotice = (await screen.findByRole('status')).textContent
    first.unmount()
    renderRoutes(routes, '/password-reset')
    await user.type(await screen.findByLabelText('이메일'), 'b@example.com')
    await user.click(screen.getByRole('button', { name: '재설정 메일 받기' }))
    const secondNotice = (await screen.findByRole('status')).textContent

    // then: 이메일 값이 안내에 섞이지 않아 두 안내가 같다
    expect(firstNotice).toContain('가입된 이메일이라면')
    expect(secondNotice).toBe(firstNotice)
    expect(bodies).toEqual([{ email: 'a@example.com' }, { email: 'b@example.com' }])
  })
})
