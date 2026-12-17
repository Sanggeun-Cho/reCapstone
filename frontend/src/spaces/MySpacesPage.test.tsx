import { screen, within } from '@testing-library/react'
import { http, HttpResponse } from 'msw'
import { describe, expect, it } from 'vitest'
import { routes } from '../app/routes'
import { mockSignedIn } from '../test/groupsApi'
import { renderRoutes } from '../test/render'
import { server } from '../test/server'
import { MY_SPACES_URL } from '../test/spacesApi'

describe('내 스페이스 화면', () => {
  it('FE4-26: 담당 스페이스와 인수 스페이스를 역할로 구분해 보여 준다', async () => {
    // 근거: 정책 4.3, 이슈 #59 FE4-26
    // given
    mockSignedIn()
    server.use(
      http.get(MY_SPACES_URL, () =>
        HttpResponse.json({
          items: [
            { id: 7, name: '재무 스페이스', group: { id: 1, name: '재무팀' }, assignee: { id: 1, name: '조상근' }, myRole: 'ASSIGNEE' },
            {
              id: 8,
              name: '인사 스페이스',
              group: { id: 2, name: '인사팀' },
              assignee: { id: 2, name: '김인계' },
              myRole: 'RECEIVER',
              ongoingHandover: { id: 5, status: 'RECEIVER_TURN', expiresAt: '2026-12-24T00:00:00Z' },
            },
          ],
          nextCursor: null,
        }),
      ),
    )

    // when
    renderRoutes(routes, '/me/spaces')

    // then
    const table = await screen.findByRole('table', { name: '내 스페이스' })
    const rows = within(table).getAllByRole('row').slice(1)
    expect(rows).toHaveLength(2)
    expect(rows[0]).toHaveTextContent('재무 스페이스')
    expect(rows[0]).toHaveTextContent('담당')
    expect(rows[1]).toHaveTextContent('인사 스페이스')
    expect(rows[1]).toHaveTextContent('인수')
    expect(within(rows[0] as HTMLElement).getByRole('link', { name: '재무 스페이스' })).toHaveAttribute('href', '/spaces/7')
  })

  it('FE4-26: 담당하거나 인수할 스페이스가 없으면 빈 상태를 보여 준다', async () => {
    // 근거: 이슈 #59 FE4-26 (빈 상태)
    // given
    mockSignedIn()
    server.use(http.get(MY_SPACES_URL, () => HttpResponse.json({ items: [], nextCursor: null })))

    // when
    renderRoutes(routes, '/me/spaces')

    // then
    expect(await screen.findByText('담당하거나 인수할 스페이스가 없어요')).toBeInTheDocument()
    expect(screen.queryByRole('table', { name: '내 스페이스' })).not.toBeInTheDocument()
  })
})
