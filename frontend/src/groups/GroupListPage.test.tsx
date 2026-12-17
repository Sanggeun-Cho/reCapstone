import { screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { http, HttpResponse } from 'msw'
import { describe, expect, it } from 'vitest'
import { routes } from '../app/routes'
import { renderRoutes } from '../test/render'
import { server } from '../test/server'
import { GROUPS_URL, groupDetail, groupSummary, GROUP_URL, mockSignedIn } from '../test/groupsApi'

describe('그룹 목록 화면', () => {
  it('FE3-01: 내 그룹의 이름과 역할을 보여 주고, 누르면 상세로 이동한다', async () => {
    // 근거: 이슈 #58 FE3-01
    // given
    mockSignedIn()
    server.use(
      http.get(GROUPS_URL, () =>
        HttpResponse.json({ items: [groupSummary(1, '재무팀', true), groupSummary(2, '독서 동아리', false)], nextCursor: null }),
      ),
      http.get(GROUP_URL, () => HttpResponse.json(groupDetail())),
    )
    const user = userEvent.setup()
    const { router } = renderRoutes(routes, '/groups')

    // when
    const list = await screen.findByRole('list', { name: '내 그룹' })
    const items = within(list).getAllByRole('listitem')

    // then: 이름과 역할이 함께 보인다
    expect(items).toHaveLength(2)
    expect(items[0]).toHaveTextContent('재무팀')
    expect(items[0]).toHaveTextContent('OWNER')
    expect(items[1]).toHaveTextContent('독서 동아리')
    expect(items[1]).toHaveTextContent('멤버')
    expect(items[1]).not.toHaveTextContent('OWNER')
    await user.click(within(list).getByRole('link', { name: /독서 동아리/ }))
    expect(router.state.location.pathname).toBe('/groups/2')
  })

  it('FE3-02: 그룹이 없으면 빈 상태 안내와 "그룹 만들기" 버튼을 보여 준다', async () => {
    // 근거: 이슈 #58 FE3-02
    // given
    mockSignedIn()
    server.use(http.get(GROUPS_URL, () => HttpResponse.json({ items: [], nextCursor: null })))

    // when
    renderRoutes(routes, '/groups')

    // then
    expect(await screen.findByText('아직 속한 그룹이 없어요')).toBeInTheDocument()
    expect(screen.getByRole('button', { name: '그룹 만들기' })).toBeInTheDocument()
    expect(screen.queryByRole('list', { name: '내 그룹' })).not.toBeInTheDocument()
  })

  it('FE3-X1: 다음 페이지가 있으면 "더 보기"로 이어서 불러온다', async () => {
    // 근거: openapi GET /groups 커서 페이지(nextCursor). 명세에 없는 경계 케이스를 더함
    // given
    mockSignedIn()
    const cursors: Array<string | null> = []
    server.use(
      http.get(GROUPS_URL, ({ request }) => {
        const cursor = new URL(request.url).searchParams.get('cursor')
        cursors.push(cursor)
        return cursor
          ? HttpResponse.json({ items: [groupSummary(2, '둘째 그룹', false)], nextCursor: null })
          : HttpResponse.json({ items: [groupSummary(1, '첫째 그룹', true)], nextCursor: 'CUR1' })
      }),
    )
    const user = userEvent.setup()
    renderRoutes(routes, '/groups')

    // when
    await user.click(await screen.findByRole('button', { name: '더 보기' }))

    // then
    expect(await screen.findByText('둘째 그룹')).toBeInTheDocument()
    expect(screen.getByText('첫째 그룹')).toBeInTheDocument()
    expect(cursors).toEqual([null, 'CUR1'])
    expect(screen.queryByRole('button', { name: '더 보기' })).not.toBeInTheDocument()
  })
})
