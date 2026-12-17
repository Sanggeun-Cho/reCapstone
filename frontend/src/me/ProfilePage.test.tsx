import { screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { delay, http, HttpResponse } from 'msw'
import { describe, expect, it } from 'vitest'
import { routes } from '../app/routes'
import { csrfHandler, ME, problem } from '../test/api'
import { renderRoutes } from '../test/render'
import { server } from '../test/server'

const ME_URL = '*/api/v1/users/me'
const NOTIFY = '*/api/v1/users/me/notification-settings'

describe('내 정보 화면', () => {
  it('FE1-16: 이름을 고쳐 저장하면 PUT을 호출하고 저장 성공 안내를 보여 준다', async () => {
    // 근거: 이슈 #56 FE1-16, 정책 7.1 (수정 가능한 값은 이름과 업무 전화번호)
    // given
    let body: unknown
    server.use(
      csrfHandler,
      http.get(ME_URL, () => HttpResponse.json(ME)),
      http.put(ME_URL, async ({ request }) => {
        body = await request.json()
        return HttpResponse.json({ ...ME, name: '조새이름' })
      }),
    )
    const user = userEvent.setup()
    renderRoutes(routes, '/me')
    const name = await screen.findByLabelText('이름')

    // when
    await user.clear(name)
    await user.type(name, '조새이름')
    await user.click(screen.getByRole('button', { name: '저장' }))

    // then
    expect(await screen.findByText('저장했어요')).toBeInTheDocument()
    expect(body).toEqual({ name: '조새이름', workPhone: '010-1234-5678' })
  })

  it('FE1-16: 이름을 비우고 저장하면 서버의 필드 오류가 이름 칸 아래에 나온다', async () => {
    // 근거: 이슈 #56 FE1-16, 화면 설계 "입력 오류는 필드 아래에"
    // given
    server.use(
      csrfHandler,
      http.get(ME_URL, () => HttpResponse.json(ME)),
      http.put(ME_URL, () =>
        problem(400, 'INVALID_INPUT', '입력 오류', { errors: [{ field: 'name', message: '이름을 입력해 주세요.' }] }),
      ),
    )
    const user = userEvent.setup()
    renderRoutes(routes, '/me')
    const name = await screen.findByLabelText('이름')

    // when
    await user.clear(name)
    await user.click(screen.getByRole('button', { name: '저장' }))

    // then
    await screen.findByText('이름을 입력해 주세요.')
    expect(name).toBeInvalid()
    expect(name).toHaveAccessibleDescription('이름을 입력해 주세요.')
    expect(screen.queryByText('저장했어요')).not.toBeInTheDocument()
  })

  it('FE1-17: 알림 메일을 끄면 곧바로 꺼진 모양이 되고 PUT notification-settings를 호출한다', async () => {
    // 근거: 이슈 #56 FE1-17, 정책 7.7
    // given
    let body: unknown
    server.use(
      csrfHandler,
      http.get(ME_URL, () => HttpResponse.json(ME)),
      http.put(NOTIFY, async ({ request }) => {
        body = await request.json()
        await delay(50)
        return new HttpResponse(null, { status: 204 })
      }),
    )
    const user = userEvent.setup()
    renderRoutes(routes, '/me')
    const toggle = await screen.findByRole('checkbox', { name: '알림 메일 받기' })
    expect(toggle).toBeChecked()

    // when
    await user.click(toggle)

    // then: 응답을 기다리지 않고 바로 바뀐다(낙관적 갱신)
    expect(toggle).not.toBeChecked()
    await waitFor(() => expect(body).toEqual({ mailEnabled: false }))
    expect(toggle).not.toBeChecked()
  })

  it('FE1-17: 저장이 실패하면 토글을 되돌리고 오류를 보여 준다', async () => {
    // 근거: 이슈 #56 FE1-17 "낙관적 갱신 후 실패 시 되돌림"
    // given
    let release: () => void = () => {}
    const gate = new Promise<void>((resolve) => {
      release = resolve
    })
    server.use(
      csrfHandler,
      http.get(ME_URL, () => HttpResponse.json(ME)),
      http.put(NOTIFY, async () => {
        await gate
        return problem(500, 'INTERNAL_ERROR', '서버 오류')
      }),
    )
    const user = userEvent.setup()
    renderRoutes(routes, '/me')
    const toggle = await screen.findByRole('checkbox', { name: '알림 메일 받기' })

    // when
    await user.click(toggle)
    expect(toggle).not.toBeChecked()
    release()

    // then
    expect(await screen.findByRole('alert')).toBeInTheDocument()
    expect(toggle).toBeChecked()
  })

  it('FE1-24: 내 정보를 불러오는 동안 스켈레톤을 보여 준다', async () => {
    // 근거: 이슈 #56 FE1-24, 이슈 #55 공용 상태 표시
    // given
    server.use(http.get(ME_URL, async () => {
      await delay('infinite')
      return HttpResponse.json(ME)
    }))

    // when
    renderRoutes(routes, '/me')

    // then
    expect(await screen.findByRole('status', { name: '내 정보를 불러오는 중' })).toBeInTheDocument()
    expect(screen.queryByLabelText('이름')).not.toBeInTheDocument()
  })
})
