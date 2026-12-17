import { screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { http, HttpResponse } from 'msw'
import { describe, expect, it } from 'vitest'
import { routes } from '../../app/routes'
import { ME } from '../../test/api'
import { HANDOVER_URL, handoverDetail, mockReadiness, problem } from '../../test/handoverApi'
import { renderRoutes } from '../../test/render'
import { server } from '../../test/server'
import { HANDOVERS_URL, SPACE_ID, TRASH_URL, mockSpace, trashItem } from '../../test/spacesApi'

const PATH = `/spaces/${SPACE_ID}/handovers/new`

function mockStartable(options: { ready?: boolean; trashed?: boolean } = {}) {
  const { ready = true, trashed = false } = options
  mockSpace({ role: 'ASSIGNEE' })
  mockReadiness(ready)
  server.use(http.get(TRASH_URL, () => HttpResponse.json(trashed ? [trashItem(30, '계약서.pdf')] : [])))
}

describe('인계 시작 화면', () => {
  it('FE7-01: 시작 조건을 모두 채우면 체크리스트가 모두 충족이고 인수자를 고를 수 있다', async () => {
    // 근거: 정책 5.1, 이슈 #62 FE7-01
    // given
    mockStartable()
    const user = userEvent.setup()

    // when
    renderRoutes(routes, PATH)

    // then
    const list = await screen.findByRole('list', { name: '시작 조건' })
    expect(within(list).getAllByText('충족')).toHaveLength(2)
    expect(within(list).queryByText('미충족')).not.toBeInTheDocument()
    const email = screen.getByLabelText('인수자 이메일')
    expect(email).toBeEnabled()
    await user.type(email, 'user3@example.com')
    expect(screen.getByRole('button', { name: '인계 시작' })).toBeEnabled()
  })

  it('FE7-02: 시작 전 확인이 통과하지 않았거나 휴지통이 비어 있지 않으면 시작 버튼이 꺼지고 이동 링크가 나온다', async () => {
    // 근거: 정책 5.1, 9.4, 이슈 #62 FE7-02
    // given
    mockStartable({ ready: false, trashed: true })
    const user = userEvent.setup()

    // when
    renderRoutes(routes, PATH)
    const list = await screen.findByRole('list', { name: '시작 조건' })
    await user.type(screen.getByLabelText('인수자 이메일'), 'user3@example.com')

    // then
    expect(within(list).getAllByText('미충족')).toHaveLength(2)
    expect(screen.getByRole('button', { name: '인계 시작' })).toBeDisabled()
    expect(within(list).getByRole('link', { name: '휴지통 열기' })).toHaveAttribute('href', `/spaces/${SPACE_ID}/trash`)
    expect(within(list).getByRole('link', { name: '점검하러 가기' })).toHaveAttribute('href', `/spaces/${SPACE_ID}/handover-document`)
  })

  it('FE7-03: 인수자를 고르고 확인하면 POST한 뒤 인계 상세로 이동한다', async () => {
    // 근거: 정책 5.1, 이슈 #62 FE7-03
    // given
    mockStartable()
    let body: unknown
    server.use(
      http.post(HANDOVERS_URL, async ({ request }) => {
        body = await request.json()
        return HttpResponse.json(handoverDetail(), { status: 201 })
      }),
      http.get(HANDOVER_URL, () => HttpResponse.json(handoverDetail())),
    )
    const user = userEvent.setup()
    renderRoutes(routes, PATH)

    // when
    await user.type(await screen.findByLabelText('인수자 이메일'), 'user3@example.com')
    await user.click(screen.getByRole('button', { name: '인계 시작' }))
    const dialog = await screen.findByRole('dialog')
    expect(within(dialog).getByText('시작하면 스페이스가 읽기 전용이 돼요')).toBeInTheDocument()
    expect(body).toBeUndefined()
    await user.click(within(dialog).getByRole('button', { name: '시작' }))

    // then
    expect(await screen.findByRole('heading', { name: '인계 상세' })).toBeInTheDocument()
    expect(body).toEqual({ receiverEmail: 'user3@example.com' })
  })

  it('FE7-04: 본인을 인수자로 입력하면 요청 없이 안내하고, 그룹 멤버가 아니라는 400은 오류 문구로 보인다', async () => {
    // 근거: 정책 5.1, 이슈 #62 FE7-04
    // given
    mockStartable()
    let posts = 0
    server.use(
      http.post(HANDOVERS_URL, () => {
        posts += 1
        return problem(400, 'NOT_GROUP_MEMBER', '그룹 멤버만 지정할 수 있습니다.')
      }),
    )
    const user = userEvent.setup()
    renderRoutes(routes, PATH)
    const email = await screen.findByLabelText('인수자 이메일')

    // when: 본인 이메일
    await user.type(email, ME.email ?? '')
    await user.click(screen.getByRole('button', { name: '인계 시작' }))

    // then
    expect(await screen.findByText('본인에게는 인계할 수 없어요')).toBeInTheDocument()
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument()
    expect(posts).toBe(0)

    // when: 멤버가 아닌 이메일
    await user.clear(email)
    await user.type(email, 'outsider@example.com')
    await user.click(screen.getByRole('button', { name: '인계 시작' }))
    await user.click(within(await screen.findByRole('dialog')).getByRole('button', { name: '시작' }))

    // then
    expect(await screen.findByText('그룹 멤버만 지정할 수 있습니다.')).toBeInTheDocument()
    expect(posts).toBe(1)
  })

  it.each([
    ['HANDOVER_IN_PROGRESS', '인계가 진행 중이라 변경할 수 없습니다. 인계가 끝나거나 취소된 뒤 다시 시도해 주세요.'],
    ['TRASH_NOT_EMPTY', '휴지통에 항목이 남아 있어 인계를 시작할 수 없습니다. 휴지통을 비우거나 항목을 복구해 주세요.'],
    ['HANDOVER_NOT_READY', '인계를 시작하기 전에 채워야 할 내용이 있습니다. 확인 결과를 보고 보완해 주세요.'],
  ])('FE7-05: 409 %s는 각 안내로 보인다', async (code, message) => {
    // 근거: 정책 5.1, 5.2, 이슈 #62 FE7-05
    // given
    mockStartable()
    server.use(http.post(HANDOVERS_URL, () => problem(409, code, '충돌')))
    const user = userEvent.setup()
    renderRoutes(routes, PATH)

    // when
    await user.type(await screen.findByLabelText('인수자 이메일'), 'user3@example.com')
    await user.click(screen.getByRole('button', { name: '인계 시작' }))
    await user.click(within(await screen.findByRole('dialog')).getByRole('button', { name: '시작' }))

    // then
    expect(await screen.findByText(message)).toBeInTheDocument()
  })
})
