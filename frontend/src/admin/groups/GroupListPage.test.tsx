import { screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { HttpResponse } from 'msw'
import { describe, expect, it } from 'vitest'
import { routes } from '../../app/routes'
import { GROUPS_URL, groupRow, mockOperator, pageOf, record } from '../../test/adminApi'
import { renderRoutes } from '../../test/render'

describe('그룹 목록', () => {
  it('FE9-15: 보관 그룹을 포함해 보여 주고 상태 필터로 다시 조회한다', async () => {
    // 근거: 이슈 #64 범위 `/admin/groups` "그룹 목록(보관 포함)", 정책 10.6 (명세에 없는 화면을 더함)
    // given
    mockOperator()
    const active = groupRow(3, '재무팀')
    const archived = groupRow(4, '옛 동아리', { deletedAt: '2026-12-10T00:00:00Z' })
    const calls = record('get', GROUPS_URL, (call) =>
      HttpResponse.json(pageOf(call.search.get('state') === 'ARCHIVED' ? [archived] : [active, archived])),
    )
    renderRoutes(routes, '/admin/groups')
    const table = () => within(screen.getByRole('table', { name: '그룹 목록' }))

    // then: 처음에는 전체(보관 포함)
    expect(await screen.findByRole('link', { name: '재무팀' })).toHaveAttribute('href', '/admin/groups/3')
    expect(calls[0]?.search.get('state')).toBe('ALL')
    expect(table().getByText('보관 중')).toBeInTheDocument()

    // when
    await userEvent.selectOptions(screen.getByLabelText('상태'), 'ARCHIVED')

    // then
    await screen.findByRole('link', { name: '옛 동아리' })
    expect(table().queryByRole('link', { name: '재무팀' })).not.toBeInTheDocument()
    expect(calls.at(-1)?.search.get('state')).toBe('ARCHIVED')
  })

  it('FE9-15: 검색어로 q를 보내고, 결과가 없으면 안내를 보여 준다', async () => {
    // 근거: 이슈 #64 화면 설계 "모든 목록에 필터(검색어·상태·역할)" (명세에 없는 확인을 더함)
    // given
    mockOperator()
    const calls = record('get', GROUPS_URL, (call) => HttpResponse.json(pageOf(call.search.get('q') ? [] : [groupRow(3, '재무팀')])))
    renderRoutes(routes, '/admin/groups')
    await screen.findByRole('link', { name: '재무팀' })

    // when
    const user = userEvent.setup()
    await user.type(screen.getByLabelText('검색어'), '없는그룹')
    await user.click(screen.getByRole('button', { name: '검색' }))

    // then
    expect(await screen.findByText('검색 결과가 없어요')).toBeInTheDocument()
    expect(calls.at(-1)?.search.get('q')).toBe('없는그룹')
  })
})
