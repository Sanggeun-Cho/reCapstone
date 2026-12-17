import { screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { http, HttpResponse } from 'msw'
import { describe, expect, it } from 'vitest'
import { routes } from '../app/routes'
import { problem } from '../test/api'
import { renderRoutes } from '../test/render'
import { server } from '../test/server'
import { CHANGES_URL, FORCED_URL, SPACE_ID, mockSpace } from '../test/spacesApi'

const PATH = `/spaces/${SPACE_ID}/assignee`

describe('긴급 재지정 창', () => {
  it('FE4-09: 사유를 비우면 보내지 않고, 사유를 쓰면 POST 뒤 담당자와 인계 잠금이 풀린다', async () => {
    // 근거: 정책 3.3(사유 필수, 진행 중 인계 취소), 이슈 #59 FE4-09
    // given
    const state = mockSpace({ role: 'OWNER', locked: true })
    let posts: unknown[] = []
    server.use(
      http.get(CHANGES_URL, () => HttpResponse.json([])),
      http.post(FORCED_URL, async ({ request }) => {
        posts = [...posts, await request.json()]
        state.assignee = { id: 3, name: '이인수' }
        state.locked = false
        return HttpResponse.json({ id: SPACE_ID, name: '재무 스페이스', assignee: state.assignee })
      }),
    )
    const user = userEvent.setup()
    renderRoutes(routes, PATH)
    expect(await screen.findByText('인계 중이라 읽기만 가능해요')).toBeInTheDocument()

    // when: 사유 없이 제출
    await user.click(screen.getByRole('button', { name: '긴급 재지정' }))
    const dialog = await screen.findByRole('dialog', { name: '긴급 재지정' })
    await user.selectOptions(within(dialog).getByLabelText('새 담당자'), '이인수')
    await user.click(within(dialog).getByRole('button', { name: '재지정' }))

    // then
    expect(await within(dialog).findByText('사유를 입력해 주세요.')).toBeInTheDocument()
    expect(posts).toHaveLength(0)

    // when: 사유를 쓰고 제출
    await user.type(within(dialog).getByLabelText('사유'), '퇴사 예정')
    await user.click(within(dialog).getByRole('button', { name: '재지정' }))

    // then
    expect(await screen.findByText('이인수', { selector: 'dd' })).toBeInTheDocument()
    expect(posts).toEqual([{ userId: 3, reason: '퇴사 예정' }])
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument()
    expect(screen.queryByText('인계 중이라 읽기만 가능해요')).not.toBeInTheDocument()
  })

  it('FE4-09: 새 담당자를 비워 두면 userId 없이 보내 공석으로 만든다', async () => {
    // 근거: 정책 3.3 제2항, 이슈 #59 FE4-09
    // given
    mockSpace({ role: 'OWNER' })
    let posted: unknown
    server.use(
      http.get(CHANGES_URL, () => HttpResponse.json([])),
      http.post(FORCED_URL, async ({ request }) => {
        posted = await request.json()
        return HttpResponse.json({ id: SPACE_ID, name: '재무 스페이스' })
      }),
    )
    const user = userEvent.setup()
    renderRoutes(routes, PATH)

    // when
    await user.click(await screen.findByRole('button', { name: '긴급 재지정' }))
    const dialog = await screen.findByRole('dialog', { name: '긴급 재지정' })
    await user.type(within(dialog).getByLabelText('사유'), '담당 해제')
    await user.click(within(dialog).getByRole('button', { name: '재지정' }))

    // then
    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument())
    expect(posted).toEqual({ reason: '담당 해제' })
  })

  it('FE4-09: 그룹 멤버가 아니라는 오류는 창 안에 보인다', async () => {
    // 근거: 정책 3.3, 이슈 #59 FE4-09
    // given
    mockSpace({ role: 'OWNER' })
    server.use(
      http.get(CHANGES_URL, () => HttpResponse.json([])),
      http.post(FORCED_URL, () => problem(409, 'NOT_GROUP_MEMBER', '멤버 아님')),
    )
    const user = userEvent.setup()
    renderRoutes(routes, PATH)

    // when
    await user.click(await screen.findByRole('button', { name: '긴급 재지정' }))
    const dialog = await screen.findByRole('dialog', { name: '긴급 재지정' })
    await user.selectOptions(within(dialog).getByLabelText('새 담당자'), '이인수')
    await user.type(within(dialog).getByLabelText('사유'), '교체')
    await user.click(within(dialog).getByRole('button', { name: '재지정' }))

    // then
    expect(await within(dialog).findByText('그룹 멤버만 지정할 수 있습니다.')).toBeInTheDocument()
  })
})
