import { screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { HttpResponse } from 'msw'
import { describe, expect, it } from 'vitest'
import { routes } from '../../app/routes'
import { LOGS_URL, logRow, mockOperator, pageOf, record } from '../../test/adminApi'
import { renderRoutes } from '../../test/render'

describe('운영 기록', () => {
  it('FE9-23: 시각·운영자·동작·대상·사유를 표로 보여 준다', async () => {
    // 근거: 이슈 #64 FE9-23, 정책 10.4
    // given
    mockOperator()
    record('get', LOGS_URL, () =>
      HttpResponse.json(
        pageOf([
          logRow(2, { action: 'USER_SUSPENDED', targetType: 'USER', targetId: 7, reason: '약관 위반 신고', occurredAt: '2026-12-17T05:00:00Z' }),
          logRow(1, { action: 'GROUP_RESTORED', targetType: 'GROUP', targetId: 3, reason: '실수로 삭제', occurredAt: '2026-12-16T01:30:00Z' }),
        ]),
      ),
    )

    // when
    renderRoutes(routes, '/admin/logs')

    // then
    const table = within(await screen.findByRole('table', { name: '운영 기록' }))
    const [, first, second] = table.getAllByRole('row')
    expect(within(first!).getByText('2026-12-17 14:00')).toBeInTheDocument()
    expect(within(first!).getByText('운영자')).toBeInTheDocument()
    expect(within(first!).getByText('회원 정지')).toBeInTheDocument()
    expect(within(first!).getByRole('link', { name: '회원 #7' })).toHaveAttribute('href', '/admin/users/7')
    expect(within(first!).getByText('약관 위반 신고')).toBeInTheDocument()
    expect(within(second!).getByText('그룹 복구')).toBeInTheDocument()
    expect(within(second!).getByRole('link', { name: '그룹 #3' })).toHaveAttribute('href', '/admin/groups/3')
  })

  it('FE9-23: 페이지 번호를 고르면 page를 반영해 조회한다', async () => {
    // 근거: 이슈 #64 FE9-23 "렌더·페이징"
    // given
    mockOperator()
    const calls = record('get', LOGS_URL, () => HttpResponse.json(pageOf([logRow(1)], { totalElements: 45, totalPages: 3 })))
    renderRoutes(routes, '/admin/logs')
    await screen.findByRole('table', { name: '운영 기록' })

    // when
    await userEvent.click(screen.getByRole('button', { name: '2' }))

    // then
    await screen.findByRole('button', { name: '2', current: 'page' })
    expect(calls[0]?.search.get('page')).toBe('1')
    expect(calls.at(-1)?.search.get('page')).toBe('2')
  })

  it('FE9-23: 동작과 대상 종류로 걸러 조회한다', async () => {
    // 근거: 이슈 #64 화면 설계 "모든 목록에 필터", 정책 10.6 (명세에 없는 확인을 더함)
    // given
    mockOperator()
    const calls = record('get', LOGS_URL, () => HttpResponse.json(pageOf([logRow(1)])))
    renderRoutes(routes, '/admin/logs')
    await screen.findByRole('table', { name: '운영 기록' })
    const user = userEvent.setup()

    // when
    await user.selectOptions(screen.getByLabelText('동작'), 'HANDOVER_CANCELLED')
    await user.selectOptions(screen.getByLabelText('대상 종류'), 'HANDOVER')

    // then
    await screen.findByRole('table', { name: '운영 기록' })
    const last = calls.at(-1)
    expect(last?.search.get('action')).toBe('HANDOVER_CANCELLED')
    expect(last?.search.get('targetType')).toBe('HANDOVER')
    expect(last?.search.get('page')).toBe('1')
  })

  it('FE9-23: 기록이 없으면 안내를 보여 준다', async () => {
    // 근거: 이슈 #64 FE9-23 (명세에 없는 경계를 더함)
    // given
    mockOperator()
    record('get', LOGS_URL, () => HttpResponse.json(pageOf([])))

    // when
    renderRoutes(routes, '/admin/logs')

    // then
    expect(await screen.findByText('운영 기록이 없어요')).toBeInTheDocument()
  })
})
