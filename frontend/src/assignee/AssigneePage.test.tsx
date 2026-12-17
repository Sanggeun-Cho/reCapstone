import { screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { http, HttpResponse } from 'msw'
import { describe, expect, it } from 'vitest'
import { routes } from '../app/routes'
import { problem } from '../test/api'
import { renderRoutes } from '../test/render'
import { server } from '../test/server'
import { ASSIGNEE_URL, CHANGES_URL, SPACE_ID, mockSpace } from '../test/spacesApi'

const PATH = `/spaces/${SPACE_ID}/assignee`

describe('담당자 화면', () => {
  it('FE4-06: OWNER가 멤버를 골라 지정하면 PUT 뒤 현재 담당자가 바뀐다', async () => {
    // 근거: 정책 3.2, 이슈 #59 FE4-06
    // given
    const state = mockSpace({ role: 'OWNER', vacant: true })
    let put: unknown
    server.use(
      http.get(CHANGES_URL, () => HttpResponse.json([])),
      http.put(ASSIGNEE_URL, async ({ request }) => {
        put = await request.json()
        state.assignee = { id: 2, name: '김인계' }
        return HttpResponse.json({ id: SPACE_ID, name: '재무 스페이스', assignee: state.assignee })
      }),
    )
    const user = userEvent.setup()
    renderRoutes(routes, PATH)

    // when
    await user.selectOptions(await screen.findByLabelText('담당자'), '김인계')
    await user.click(screen.getByRole('button', { name: '지정' }))

    // then
    expect(await screen.findByText('김인계', { selector: 'dd' })).toBeInTheDocument()
    expect(put).toEqual({ userId: 2 })
    expect(screen.queryByRole('button', { name: '지정' })).not.toBeInTheDocument()
  })

  it('FE4-07: 이미 담당자가 있다는 409는 오류 문구로 보여 준다', async () => {
    // 근거: 정책 3.2, 이슈 #59 FE4-07
    // given: 화면을 연 뒤 다른 곳에서 먼저 지정된 상황
    mockSpace({ role: 'OWNER', vacant: true })
    server.use(
      http.get(CHANGES_URL, () => HttpResponse.json([])),
      http.put(ASSIGNEE_URL, () => problem(409, 'ASSIGNEE_ALREADY_SET', '이미 담당자가 있습니다')),
    )
    const user = userEvent.setup()
    renderRoutes(routes, PATH)

    // when
    await user.selectOptions(await screen.findByLabelText('담당자'), '이인수')
    await user.click(screen.getByRole('button', { name: '지정' }))

    // then
    expect(await screen.findByText('이미 담당자가 있습니다. 담당자를 바꾸려면 인계나 긴급 재지정을 하세요.')).toBeInTheDocument()
  })

  it('FE4-07: 인계 중이라는 409도 오류 문구로 보여 준다', async () => {
    // 근거: 정책 3.2, 이슈 #59 FE4-07
    // given
    mockSpace({ role: 'OWNER', vacant: true })
    server.use(
      http.get(CHANGES_URL, () => HttpResponse.json([])),
      http.put(ASSIGNEE_URL, () => problem(409, 'HANDOVER_IN_PROGRESS', '인계 중')),
    )
    const user = userEvent.setup()
    renderRoutes(routes, PATH)

    // when
    await user.selectOptions(await screen.findByLabelText('담당자'), '이인수')
    await user.click(screen.getByRole('button', { name: '지정' }))

    // then
    expect(await screen.findByText('인계가 진행 중이라 변경할 수 없습니다. 인계가 끝나거나 취소된 뒤 다시 시도해 주세요.')).toBeInTheDocument()
  })

  it('FE4-08: 변경 이력을 시간순 표로 보여 준다(누가·언제·누구로)', async () => {
    // 근거: 정책 3.2, 이슈 #59 FE4-08
    // given: 응답은 일부러 뒤섞인 순서로 준다
    mockSpace({ role: 'OWNER' })
    server.use(
      http.get(CHANGES_URL, () =>
        HttpResponse.json([
          {
            id: 2,
            type: 'HANDOVER',
            from: { id: 3, name: '이인수', withdrawn: false },
            to: { id: 2, name: '김인계', withdrawn: false },
            actor: { id: 3, name: '이인수', withdrawn: false },
            occurredAt: '2026-12-08T01:00:00Z',
          },
          {
            id: 1,
            type: 'INITIAL',
            to: { id: 3, name: '이인수', withdrawn: false },
            actor: { id: 1, name: '조상근', withdrawn: false },
            occurredAt: '2026-12-02T01:00:00Z',
          },
          {
            id: 3,
            type: 'FORCED',
            from: { id: 2, name: '김인계', withdrawn: true },
            to: { id: 1, name: '조상근', withdrawn: false },
            actor: { id: 1, name: '조상근', withdrawn: false },
            reason: '퇴사',
            occurredAt: '2026-12-12T01:00:00Z',
          },
        ]),
      ),
    )

    // when
    renderRoutes(routes, PATH)

    // then
    const table = await screen.findByRole('table', { name: '담당자 변경 이력' })
    const rows = within(table).getAllByRole('row').slice(1)
    expect(rows).toHaveLength(3)
    expect(rows[0]).toHaveTextContent('2026-12-02 10:00')
    expect(rows[0]).toHaveTextContent('최초 지정')
    expect(rows[0]).toHaveTextContent('이인수')
    expect(rows[1]).toHaveTextContent('2026-12-08 10:00')
    expect(rows[1]).toHaveTextContent('인계 완료')
    expect(rows[2]).toHaveTextContent('2026-12-12 10:00')
    expect(rows[2]).toHaveTextContent('긴급 재지정')
    expect(rows[2]).toHaveTextContent('김인계 (탈퇴)')
    expect(rows[2]).toHaveTextContent('퇴사')
  })

  it('FE4-06: 담당자 본인은 지정·긴급 재지정 없이 현재 담당자와 이력만 본다', async () => {
    // 근거: 정책 3.2(변경 이력은 OWNER와 현재 담당자), 3.3, 이슈 #59 FE4-06
    // given
    mockSpace({ role: 'ASSIGNEE' })
    server.use(http.get(CHANGES_URL, () => HttpResponse.json([])))

    // when
    renderRoutes(routes, PATH)

    // then
    expect(await screen.findByText('조상근', { selector: 'dd' })).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: '긴급 재지정' })).not.toBeInTheDocument()
    expect(screen.queryByRole('button', { name: '지정' })).not.toBeInTheDocument()
  })
})
