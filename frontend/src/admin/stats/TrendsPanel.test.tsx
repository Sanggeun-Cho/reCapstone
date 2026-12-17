import { fireEvent, screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { http, HttpResponse } from 'msw'
import { describe, expect, it } from 'vitest'
import { routes } from '../../app/routes'
import { mockOperator, OVERVIEW_URL, overview, record, TRENDS_URL, trends } from '../../test/adminApi'
import { problem } from '../../test/api'
import { renderRoutes } from '../../test/render'
import { server } from '../../test/server'

const WEEKLY = trends({
  unit: 'WEEK',
  from: '2026-11-02',
  to: '2026-11-22',
  buckets: [
    { start: '2026-11-02', end: '2026-11-08', signups: 11, withdrawals: 0, handoversStarted: 1, handoversCompleted: 1, handoversCanceled: 0, handoversExpired: 0, chatQuestions: 40 },
    { start: '2026-11-09', end: '2026-11-15', signups: 9, withdrawals: 2, handoversStarted: 2, handoversCompleted: 0, handoversCanceled: 1, handoversExpired: 0, chatQuestions: 35 },
  ],
})

function setup(respond: Parameters<typeof record>[2]) {
  mockOperator()
  server.use(http.get(OVERVIEW_URL, () => HttpResponse.json(overview())))
  const calls = record('get', TRENDS_URL, respond)
  renderRoutes(routes, '/admin')
  return calls
}

async function search(unit: string, from: string, to: string) {
  await userEvent.selectOptions(await screen.findByLabelText('단위'), unit)
  fireEvent.change(screen.getByLabelText('시작일'), { target: { value: from } })
  fireEvent.change(screen.getByLabelText('종료일'), { target: { value: to } })
  await userEvent.click(screen.getByRole('button', { name: '조회' }))
}

describe('기간별 추이', () => {
  it('FE9-06: 단위와 기간을 바꿔 조회하면 trends를 새 파라미터로 호출하고 표가 바뀐다', async () => {
    // 근거: 이슈 #64 FE9-06, 정책 10.5 (일·주·월 버킷, 날짜 형식 YYYY-MM-DD)
    // given: 처음에는 서버 기본값(파라미터 없음)으로 일 단위를 받는다
    const calls = setup((call) => HttpResponse.json(call.search.get('unit') === 'WEEK' ? WEEKLY : trends()))
    const table = async () => within(await screen.findByRole('table', { name: '기간별 추이' }))
    expect(await (await table()).findByText('2026-12-17')).toBeInTheDocument()
    expect(calls[0]?.search.toString()).toBe('')

    // when
    await search('WEEK', '2026-11-02', '2026-11-22')

    // then
    expect(await (await table()).findByText('2026-11-02 ~ 2026-11-08')).toBeInTheDocument()
    expect((await table()).queryByText('2026-12-17')).not.toBeInTheDocument()
    const last = calls.at(-1)
    expect(last?.search.get('unit')).toBe('WEEK')
    expect(last?.search.get('from')).toBe('2026-11-02')
    expect(last?.search.get('to')).toBe('2026-11-22')
  })

  it('FE9-07: 기간이 잘못되면(STATS_RANGE_INVALID) 오류 문구를 보이고 이전 데이터를 그대로 둔다', async () => {
    // 근거: 이슈 #64 FE9-07, 정책 10.5 (366일 이내, 오늘까지)
    // given: 첫 조회만 성공한다
    let served = 0
    const calls = setup(() => (served++ === 0 ? HttpResponse.json(trends()) : problem(400, 'STATS_RANGE_INVALID', '기간 오류')))
    expect(await within(await screen.findByRole('table', { name: '기간별 추이' })).findByText('2026-12-17')).toBeInTheDocument()

    // when
    await search('DAY', '2025-01-01', '2026-12-18')

    // then
    expect(await screen.findByRole('alert')).toHaveTextContent('조회 기간이 올바르지 않습니다')
    expect(within(screen.getByRole('table', { name: '기간별 추이' })).getByText('2026-12-17')).toBeInTheDocument()
    expect(calls.at(-1)?.search.get('from')).toBe('2025-01-01')
  })
})
