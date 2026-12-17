import { screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { http, HttpResponse } from 'msw'
import { describe, expect, it } from 'vitest'
import { routes } from '../app/routes'
import { problem } from '../test/api'
import { GROUPS_URL, groupSummary, mockSignedIn } from '../test/groupsApi'
import { renderRoutes } from '../test/render'
import { server } from '../test/server'

describe('그룹 만들기 모달', () => {
  it('FE3-03: 이름을 입력해 제출하면 201 뒤 목록이 갱신되고 모달이 닫힌다', async () => {
    // 근거: 이슈 #58 FE3-03
    // given
    mockSignedIn()
    let created = false
    let body: unknown
    server.use(
      http.get(GROUPS_URL, () =>
        HttpResponse.json({ items: created ? [groupSummary(7, '새 그룹', true)] : [], nextCursor: null }),
      ),
      http.post(GROUPS_URL, async ({ request }) => {
        body = await request.json()
        created = true
        return HttpResponse.json({ id: 7, name: '새 그룹' }, { status: 201 })
      }),
    )
    const user = userEvent.setup()
    renderRoutes(routes, '/groups')

    // when
    await user.click(await screen.findByRole('button', { name: '그룹 만들기' }))
    const dialog = await screen.findByRole('dialog', { name: '그룹 만들기' })
    await user.type(within(dialog).getByLabelText('그룹 이름'), '새 그룹')
    await user.click(within(dialog).getByRole('button', { name: '만들기' }))

    // then
    expect(await screen.findByRole('link', { name: /새 그룹/ })).toBeInTheDocument()
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument()
    expect(body).toEqual({ name: '새 그룹' })
  })

  it('FE3-04: 이름이 비어 400이 오면 이름 칸에 필드 오류를 보이고 모달은 열려 있다', async () => {
    // 근거: 이슈 #58 FE3-04, openapi GroupNameReq(minLength 1)
    // given
    mockSignedIn()
    server.use(
      http.get(GROUPS_URL, () => HttpResponse.json({ items: [], nextCursor: null })),
      http.post(GROUPS_URL, () =>
        problem(400, 'INVALID_INPUT', '입력값 오류', { errors: [{ field: 'name', message: '그룹 이름을 입력해 주세요.' }] }),
      ),
    )
    const user = userEvent.setup()
    renderRoutes(routes, '/groups')

    // when
    await user.click(await screen.findByRole('button', { name: '그룹 만들기' }))
    const dialog = await screen.findByRole('dialog', { name: '그룹 만들기' })
    await user.click(within(dialog).getByRole('button', { name: '만들기' }))

    // then
    const input = within(dialog).getByLabelText('그룹 이름')
    expect(await within(dialog).findByText('그룹 이름을 입력해 주세요.')).toBeInTheDocument()
    expect(input).toBeInvalid()
    expect(screen.getByRole('dialog', { name: '그룹 만들기' })).toBeInTheDocument()
  })

  it('FE3-X2: 취소를 누르면 요청 없이 모달이 닫힌다', async () => {
    // 근거: 명세에 없는 닫기 경로를 더함 (POST를 등록하지 않아 호출되면 테스트가 실패한다)
    // given
    mockSignedIn()
    server.use(http.get(GROUPS_URL, () => HttpResponse.json({ items: [], nextCursor: null })))
    const user = userEvent.setup()
    renderRoutes(routes, '/groups')

    // when
    await user.click(await screen.findByRole('button', { name: '그룹 만들기' }))
    const dialog = await screen.findByRole('dialog', { name: '그룹 만들기' })
    await user.click(within(dialog).getByRole('button', { name: '취소' }))

    // then
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument()
  })
})
