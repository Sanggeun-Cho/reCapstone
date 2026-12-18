import { screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { HttpResponse } from 'msw'
import { describe, expect, it } from 'vitest'
import { routes } from '../../app/routes'
import { HANDOVERS_URL, handoverRow, mockOperator, pageOf, record } from '../../test/adminApi'
import { renderRoutes } from '../../test/render'

const ONGOING = handoverRow(9)
const DONE = handoverRow(10, { status: 'CANCELED', cancelReason: 'OPERATOR_CANCELLED', endedAt: '2026-12-16T00:00:00Z' })

describe('운영자 인계 목록', () => {
  it('FE9-21: 처음에는 진행 중 인계를 보이고, 상태 필터를 전체로 바꾸면 다시 조회한다', async () => {
    // 근거: 이슈 #64 FE9-21, 정책 10.6 (ONGOING 기본, ALL은 모든 인계)
    // given
    mockOperator()
    const calls = record('get', HANDOVERS_URL, (call) => HttpResponse.json(pageOf(call.search.get('state') === 'ALL' ? [ONGOING, DONE] : [ONGOING])))
    renderRoutes(routes, '/admin/handovers')
    const table = () => within(screen.getByRole('table', { name: '인계 목록' }))

    // then: 진행 중만
    expect(await screen.findByRole('link', { name: '월말 정산' })).toHaveAttribute('href', '/admin/handovers/9')
    expect(calls[0]?.search.get('state')).toBe('ONGOING')
    expect(table().getAllByRole('row')).toHaveLength(2)
    expect(table().getByText('인수자 차례')).toBeInTheDocument()

    // when
    await userEvent.selectOptions(screen.getByLabelText('상태'), 'ALL')

    // then
    await screen.findByText('취소 (운영자 취소)')
    expect(table().getAllByRole('row')).toHaveLength(3)
    expect(calls.at(-1)?.search.get('state')).toBe('ALL')
  })

  it('FE9-21: 목록이 비면 안내를 보여 준다', async () => {
    // 근거: 이슈 #64 화면 설계 "모든 목록에 필터" (명세에 없는 경계를 더함)
    // given
    mockOperator()
    record('get', HANDOVERS_URL, () => HttpResponse.json(pageOf([])))

    // when
    renderRoutes(routes, '/admin/handovers')

    // then
    expect(await screen.findByText('인계가 없어요')).toBeInTheDocument()
  })

  it('FE9-21: 페이지 번호를 고르면 page를 반영해 조회한다', async () => {
    // 근거: 이슈 #64 화면 설계 "페이지 번호 페이징" (명세에 없는 확인을 더함)
    // given
    mockOperator()
    const calls = record('get', HANDOVERS_URL, () => HttpResponse.json(pageOf([ONGOING], { totalElements: 30, totalPages: 2 })))
    renderRoutes(routes, '/admin/handovers')
    await screen.findByRole('link', { name: '월말 정산' })

    // when
    await userEvent.click(screen.getByRole('button', { name: '2' }))

    // then
    await screen.findByRole('button', { name: '2', current: 'page' })
    expect(calls.at(-1)?.search.get('page')).toBe('2')
    expect(calls.at(-1)?.search.get('state')).toBe('ONGOING')
  })
})
