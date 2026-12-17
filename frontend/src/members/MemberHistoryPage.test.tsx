import { screen, within } from '@testing-library/react'
import { http, HttpResponse } from 'msw'
import { describe, expect, it } from 'vitest'
import { routes } from '../app/routes'
import { problem } from '../test/api'
import { GROUP_URL, HISTORY_URL, groupDetail, mockSignedIn, type GroupHistory } from '../test/groupsApi'
import { renderRoutes } from '../test/render'
import { server } from '../test/server'

const HISTORY: GroupHistory[] = [
  { type: 'JOINED', user: { id: 1, name: '조상근', withdrawn: false }, actor: { id: 1, name: '조상근', withdrawn: false }, occurredAt: '2026-12-01T00:00:00Z' },
  { type: 'JOINED', user: { id: 2, name: '김인계', withdrawn: false }, actor: { id: 2, name: '김인계', withdrawn: false }, occurredAt: '2026-12-05T00:00:00Z' },
  { type: 'LEFT', user: { id: 2, name: '김인계', withdrawn: false }, actor: { id: 2, name: '김인계', withdrawn: false }, occurredAt: '2026-12-08T03:00:00Z' },
  { type: 'REMOVED', user: { id: 3, name: '이인수', withdrawn: true }, actor: { id: 1, name: '조상근', withdrawn: false }, occurredAt: '2026-12-09T00:00:00Z' },
]

describe('멤버 이력 화면', () => {
  it('FE3-21: 가입·탈퇴·제거 사건을 시간순으로, 대상과 처리한 사람과 함께 보여 준다', async () => {
    // 근거: 이슈 #58 FE3-21, 정책 2.3 제4항 (GroupHistoryRes: JOINED·LEFT·REMOVED)
    // given
    mockSignedIn()
    server.use(
      http.get(GROUP_URL, () => HttpResponse.json(groupDetail())),
      http.get(HISTORY_URL, () => HttpResponse.json(HISTORY)),
    )

    // when
    renderRoutes(routes, '/groups/1/members/history')

    // then
    const table = await screen.findByRole('table', { name: '멤버 이력' })
    const rows = within(table).getAllByRole('row').slice(1)
    expect(rows).toHaveLength(4)
    expect(rows[0]).toHaveTextContent('2026-12-01 09:00')
    expect(rows[0]).toHaveTextContent('가입')
    expect(rows[0]).toHaveTextContent('조상근')
    expect(rows[2]).toHaveTextContent('2026-12-08 12:00')
    expect(rows[2]).toHaveTextContent('탈퇴')
    expect(rows[2]).toHaveTextContent('김인계')
    expect(rows[3]).toHaveTextContent('제거')
    expect(rows[3]).toHaveTextContent('조상근') // 제거한 사람
  })

  it('FE3-X18: 탈퇴한 사용자는 "이름 (탈퇴)"로 표시한다', async () => {
    // 근거: openapi GroupRecordedUserRef(withdrawn), 정책 7.8 제3항 ("홍길동 (탈퇴)"). 메인 승인으로 Red 이후 단정 변경
    // given
    mockSignedIn()
    server.use(
      http.get(GROUP_URL, () => HttpResponse.json(groupDetail())),
      http.get(HISTORY_URL, () => HttpResponse.json(HISTORY)),
    )

    // when
    renderRoutes(routes, '/groups/1/members/history')

    // then
    const table = await screen.findByRole('table', { name: '멤버 이력' })
    const removed = within(table).getAllByRole('row')[4]!
    expect(removed).toHaveTextContent('이인수 (탈퇴)')
  })

  it('FE3-X19: 이력이 없으면 빈 상태 문구를 보인다', async () => {
    // 근거: 명세에 없는 빈 목록 경계를 더함
    // given
    mockSignedIn()
    server.use(
      http.get(GROUP_URL, () => HttpResponse.json(groupDetail())),
      http.get(HISTORY_URL, () => HttpResponse.json([])),
    )

    // when
    renderRoutes(routes, '/groups/1/members/history')

    // then
    expect(await screen.findByText('멤버 이력이 아직 없어요')).toBeInTheDocument()
  })

  it('FE3-X20: 그룹을 볼 수 없으면(403) 그룹 상세와 같은 안내 화면을 보인다', async () => {
    // 근거: FE3-07과 같은 접근 규칙을 하위 화면에도 적용
    // given
    mockSignedIn()
    server.use(http.get(GROUP_URL, () => problem(403, 'ACCESS_DENIED', '권한 없음')))

    // when
    renderRoutes(routes, '/groups/1/members/history')

    // then
    expect(await screen.findByRole('heading', { name: '이 그룹을 볼 수 없어요' })).toBeInTheDocument()
  })
})
