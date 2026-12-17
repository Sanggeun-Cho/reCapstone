import { screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { http, HttpResponse } from 'msw'
import { describe, expect, it } from 'vitest'
import { routes } from '../app/routes'
import { problem } from '../test/api'
import { renderRoutes } from '../test/render'
import { server } from '../test/server'
import { SPACE_ID, SPACE_URL, mockSpace } from '../test/spacesApi'

const HOME = `/spaces/${SPACE_ID}`

describe('스페이스 홈 화면', () => {
  it('FE4-04: OWNER가 이름을 바꾸면 PATCH 뒤 제목이 새 이름으로 바뀐다', async () => {
    // 근거: 정책 3.1(이름 변경은 OWNER), 이슈 #59 FE4-04
    // given
    const state = mockSpace({ role: 'OWNER' })
    let patched: unknown
    server.use(
      http.patch(SPACE_URL, async ({ request }) => {
        patched = await request.json()
        state.name = '회계 스페이스'
        return HttpResponse.json({ id: SPACE_ID, name: '회계 스페이스' })
      }),
    )
    const user = userEvent.setup()
    renderRoutes(routes, HOME)
    expect(await screen.findByRole('heading', { level: 1, name: '재무 스페이스' })).toBeInTheDocument()

    // when
    await user.click(screen.getByRole('button', { name: '이름 수정' }))
    const input = screen.getByLabelText('스페이스 이름')
    await user.clear(input)
    await user.type(input, '회계 스페이스')
    await user.click(screen.getByRole('button', { name: '저장' }))

    // then
    expect(await screen.findByRole('heading', { level: 1, name: '회계 스페이스' })).toBeInTheDocument()
    expect(patched).toEqual({ name: '회계 스페이스' })
  })

  it('FE4-04: 이름 변경이 409로 거절되면 오류 문구를 보여 주고 제목은 그대로다', async () => {
    // 근거: 정책 3.1, 이슈 #59 FE4-04 (409)
    // given
    mockSpace({ role: 'OWNER' })
    server.use(http.patch(SPACE_URL, () => problem(409, 'HANDOVER_IN_PROGRESS', '인계 중')))
    const user = userEvent.setup()
    renderRoutes(routes, HOME)

    // when
    await user.click(await screen.findByRole('button', { name: '이름 수정' }))
    await user.type(screen.getByLabelText('스페이스 이름'), '2')
    await user.click(screen.getByRole('button', { name: '저장' }))

    // then
    expect(await screen.findByText('인계가 진행 중이라 변경할 수 없습니다. 인계가 끝나거나 취소된 뒤 다시 시도해 주세요.')).toBeInTheDocument()
    expect(screen.getByRole('heading', { level: 1, name: '재무 스페이스' })).toBeInTheDocument()
  })

  it('FE4-05: 인계가 진행 중이면 잠금 배너를 보이고 쓰기 버튼을 비활성한다', async () => {
    // 근거: 정책 4.2, 이슈 #59 FE4-05
    // given
    mockSpace({ role: 'OWNER', locked: true })

    // when
    renderRoutes(routes, HOME)

    // then
    expect(await screen.findByText('인계 중이라 읽기만 가능해요')).toBeInTheDocument()
    expect(screen.getByRole('button', { name: '이름 수정' })).toBeDisabled()
  })

  it('FE4-05: 인계가 없으면 배너가 없고, 일반 인수자에게는 이름 수정 버튼이 없다', async () => {
    // 근거: 정책 4.2, 이슈 #59 FE4-05
    // given
    mockSpace({ role: 'RECEIVER' })

    // when
    renderRoutes(routes, HOME)

    // then
    const heading = await screen.findByRole('heading', { level: 1, name: '재무 스페이스' })
    expect(heading).toBeInTheDocument()
    expect(screen.queryByText('인계 중이라 읽기만 가능해요')).not.toBeInTheDocument()
    expect(screen.queryByRole('button', { name: '이름 수정' })).not.toBeInTheDocument()
    const menu = screen.getByRole('navigation', { name: '스페이스 메뉴' })
    expect(within(menu).getByRole('link', { name: '파일' })).toBeInTheDocument()
    expect(within(menu).queryByRole('link', { name: '휴지통' })).not.toBeInTheDocument()
  })
})
