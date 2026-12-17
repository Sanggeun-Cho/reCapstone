import { screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { HttpResponse } from 'msw'
import { describe, expect, it } from 'vitest'
import { routes } from '../../app/routes'
import { mockOperator, pageOf, record, userRow, USERS_URL } from '../../test/adminApi'
import { renderRoutes } from '../../test/render'

const KIM = userRow(7, '김인계', { twoFactorEnabled: true })
const PARK = userRow(8, '박인수', { suspended: true })

function setup(respond: Parameters<typeof record>[2]) {
  mockOperator()
  const calls = record('get', USERS_URL, respond)
  const view = renderRoutes(routes, '/admin/users')
  return { calls, ...view }
}

describe('회원 목록', () => {
  it('FE9-08: 검색어를 입력해 검색하면 q로 다시 조회하고 결과 표가 바뀐다', async () => {
    // 근거: 이슈 #64 FE9-08, 정책 10.6 (이메일·이름 일부로 찾는다)
    // given: 처음에는 두 명, "김"으로 찾으면 한 명
    const { calls } = setup((call) => HttpResponse.json(pageOf(call.search.get('q') === '김' ? [KIM] : [KIM, PARK])))
    const table = () => within(screen.getByRole('table', { name: '회원 목록' }))
    expect(await screen.findByText('박인수')).toBeInTheDocument()

    // when
    const user = userEvent.setup()
    await user.type(screen.getByLabelText('검색어'), '김')
    await user.click(screen.getByRole('button', { name: '검색' }))

    // then
    await screen.findByText('김인계')
    expect(table().queryByText('박인수')).not.toBeInTheDocument()
    expect(calls.at(-1)?.search.get('q')).toBe('김')
    expect(calls.at(-1)?.search.get('page')).toBe('1')
    expect(table().getByRole('link', { name: '김인계' })).toHaveAttribute('href', '/admin/users/7')
  })

  it('FE9-08: 결과가 없으면 빈 결과 안내를 보여 준다', async () => {
    // 근거: 이슈 #64 FE9-08 "빈 결과 안내"
    // given
    setup(() => HttpResponse.json(pageOf([])))

    // then
    expect(await screen.findByText('검색 결과가 없어요')).toBeInTheDocument()
    expect(screen.queryByRole('table')).not.toBeInTheDocument()
  })

  it('FE9-09: 역할 필터와 페이지 번호를 고르면 role, page를 반영해 조회한다', async () => {
    // 근거: 이슈 #64 FE9-09, 화면 설계 "필터와 페이지 번호 페이징"
    // given
    const { calls } = setup(() => HttpResponse.json(pageOf([KIM], { totalElements: 45, totalPages: 3 })))
    await screen.findByText('김인계')
    const user = userEvent.setup()

    // when: 역할을 고르고, 2페이지로 간다
    await user.selectOptions(screen.getByLabelText('역할'), 'OPERATOR')
    await screen.findByText('김인계')
    await user.click(screen.getByRole('button', { name: '2' }))

    // then: 역할은 유지하고 page만 바뀐다
    await screen.findByRole('button', { name: '2', current: 'page' })
    const last = calls.at(-1)
    expect(last?.search.get('role')).toBe('OPERATOR')
    expect(last?.search.get('page')).toBe('2')
    expect(calls.some((call) => call.search.get('role') === 'OPERATOR' && call.search.get('page') === '1')).toBe(true)
  })

  it('FE9-09: 역할 필터를 바꾸면 1페이지부터 다시 본다', async () => {
    // 근거: 이슈 #64 FE9-09 (명세에 없는 경계를 더함: 필터를 바꿀 때 페이지 초기화)
    // given
    const { calls } = setup(() => HttpResponse.json(pageOf([KIM], { totalElements: 45, totalPages: 3 })))
    await screen.findByText('김인계')
    const user = userEvent.setup()
    await user.click(screen.getByRole('button', { name: '3' }))
    await screen.findByRole('button', { name: '3', current: 'page' })

    // when
    await user.selectOptions(screen.getByLabelText('역할'), 'USER')

    // then
    await screen.findByRole('button', { name: '1', current: 'page' })
    expect(calls.at(-1)?.search.get('role')).toBe('USER')
    expect(calls.at(-1)?.search.get('page')).toBe('1')
  })
})
