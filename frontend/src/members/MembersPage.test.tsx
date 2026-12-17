import { screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { http, HttpResponse } from 'msw'
import { describe, expect, it } from 'vitest'
import { routes } from '../app/routes'
import { problem } from '../test/api'
import {
  GROUP_URL,
  GROUPS_URL,
  LEAVE_URL,
  MEMBER_URL,
  MEMBERS,
  MEMBERS_URL,
  groupDetail,
  mockSignedIn,
  type GroupMember,
} from '../test/groupsApi'
import { renderRoutes } from '../test/render'
import { server } from '../test/server'

/** OWNER 여부는 GroupDetailRes.owner로 정해진다. ownerId가 1이면 내(ME)가 OWNER다. */
function mockMembers(ownerId: number, initial: GroupMember[] = MEMBERS) {
  mockSignedIn()
  let members = initial
  const ownerName = initial.find((item) => item.userId === ownerId)?.name ?? '조상근'
  server.use(
    http.get(GROUP_URL, () => HttpResponse.json(groupDetail({ owner: { id: ownerId, name: ownerName }, memberCount: members.length }))),
    http.get(MEMBERS_URL, () => HttpResponse.json(members)),
    http.get(GROUPS_URL, () => HttpResponse.json({ items: [], nextCursor: null })),
  )
  return {
    remove(userId: number) {
      members = members.filter((item) => item.userId !== userId)
    },
  }
}

describe('멤버 목록 화면', () => {
  it('FE3-14: 멤버 3명의 이름·역할·가입일을 보여 준다', async () => {
    // 근거: 이슈 #58 FE3-14
    // given
    mockMembers(1)

    // when
    renderRoutes(routes, '/groups/1/members')

    // then
    const table = await screen.findByRole('table', { name: '멤버 목록' })
    const rows = within(table).getAllByRole('row').slice(1) // 머리글 제외
    expect(rows).toHaveLength(3)
    expect(rows[0]).toHaveTextContent('조상근')
    expect(rows[0]).toHaveTextContent('OWNER')
    expect(rows[0]).toHaveTextContent('2026-12-01')
    expect(rows[1]).toHaveTextContent('김인계')
    expect(rows[1]).toHaveTextContent('멤버')
    expect(rows[1]).toHaveTextContent('2026-12-05')
    expect(rows[2]).toHaveTextContent('이인수')
    expect(rows[2]).toHaveTextContent('2026-12-10')
  })

  it('FE3-15: OWNER가 멤버 제거를 확인하면 DELETE 뒤 목록에서 사라진다', async () => {
    // 근거: 이슈 #58 FE3-15, 정책 2.3
    // given
    const state = mockMembers(1)
    let removed: string | undefined
    server.use(
      http.delete(MEMBER_URL, ({ params }) => {
        removed = String(params.userId)
        state.remove(Number(params.userId))
        return new HttpResponse(null, { status: 204 })
      }),
    )
    const user = userEvent.setup()
    renderRoutes(routes, '/groups/1/members')

    // when
    await user.click(await screen.findByRole('button', { name: '김인계 제거' }))
    const dialog = await screen.findByRole('dialog', { name: '멤버 제거' })
    expect(dialog).toHaveTextContent('김인계')
    await user.click(within(dialog).getByRole('button', { name: '제거하기' }))

    // then
    const table = screen.getByRole('table', { name: '멤버 목록' })
    await within(table).findByText('이인수')
    expect(within(table).queryByText('김인계')).not.toBeInTheDocument()
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument()
    expect(removed).toBe('2')
  })

  it('FE3-15: 확인 창에서 취소하면 제거 요청을 보내지 않는다', async () => {
    // 근거: 이슈 #58 화면 설계 "위험 동작은 확인 모달" (DELETE를 등록하지 않아 호출되면 실패한다)
    // given
    mockMembers(1)
    const user = userEvent.setup()
    renderRoutes(routes, '/groups/1/members')

    // when
    await user.click(await screen.findByRole('button', { name: '김인계 제거' }))
    const dialog = await screen.findByRole('dialog', { name: '멤버 제거' })
    await user.click(within(dialog).getByRole('button', { name: '취소' }))

    // then
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument()
    expect(screen.getByText('김인계')).toBeInTheDocument()
  })

  it('FE3-16: 담당 스페이스가 있는 멤버를 제거하면(409 MEMBER_HAS_RESPONSIBILITY) 담당 안내를 보이고 멤버는 남는다', async () => {
    // 근거: 이슈 #58 FE3-16, 정책 2.3
    // given
    mockMembers(1)
    server.use(http.delete(MEMBER_URL, () => problem(409, 'MEMBER_HAS_RESPONSIBILITY', '담당 있음')))
    const user = userEvent.setup()
    renderRoutes(routes, '/groups/1/members')

    // when
    await user.click(await screen.findByRole('button', { name: '김인계 제거' }))
    const dialog = await screen.findByRole('dialog', { name: '멤버 제거' })
    await user.click(within(dialog).getByRole('button', { name: '제거하기' }))

    // then
    expect(await within(dialog).findByRole('alert')).toHaveTextContent('담당 중인 스페이스')
    expect(screen.getByRole('table', { name: '멤버 목록' })).toHaveTextContent('김인계')
  })

  it('FE3-17: 일반 멤버가 그룹을 떠나면 그룹 목록으로 이동한다', async () => {
    // 근거: 이슈 #58 FE3-17, 정책 2.3
    // given
    mockMembers(2)
    let left = false
    server.use(
      http.delete(LEAVE_URL, () => {
        left = true
        return new HttpResponse(null, { status: 204 })
      }),
    )
    const user = userEvent.setup()
    const { router } = renderRoutes(routes, '/groups/1/members')

    // when
    await user.click(await screen.findByRole('button', { name: '그룹 떠나기' }))
    const dialog = await screen.findByRole('dialog', { name: '그룹 떠나기' })
    await user.click(within(dialog).getByRole('button', { name: '떠나기' }))

    // then
    expect(await screen.findByRole('heading', { name: '그룹' })).toBeInTheDocument()
    expect(router.state.location.pathname).toBe('/groups')
    expect(left).toBe(true)
  })

  it('FE3-18: OWNER가 떠나려 하면(409 OWNER_MUST_TRANSFER) 먼저 양도하라는 안내를 보이고 화면에 남는다', async () => {
    // 근거: 이슈 #58 FE3-18, 정책 2.3
    // given
    mockMembers(1)
    server.use(http.delete(LEAVE_URL, () => problem(409, 'OWNER_MUST_TRANSFER', 'OWNER 양도 필요')))
    const user = userEvent.setup()
    const { router } = renderRoutes(routes, '/groups/1/members')

    // when
    await user.click(await screen.findByRole('button', { name: '그룹 떠나기' }))
    const dialog = await screen.findByRole('dialog', { name: '그룹 떠나기' })
    await user.click(within(dialog).getByRole('button', { name: '떠나기' }))

    // then
    expect(await within(dialog).findByRole('alert')).toHaveTextContent(/먼저 .*양도/)
    expect(router.state.location.pathname).toBe('/groups/1/members')
  })

  it('FE3-X14: 일반 멤버에게는 제거·양도 버튼이 보이지 않고 떠나기만 보인다', async () => {
    // 근거: 이슈 #58 화면 설계 "일반 멤버는 읽기와 그룹 떠나기"
    // given
    mockMembers(2)

    // when
    renderRoutes(routes, '/groups/1/members')

    // then
    await screen.findByRole('table', { name: '멤버 목록' })
    expect(screen.queryByRole('button', { name: /제거$/ })).not.toBeInTheDocument()
    expect(screen.queryByRole('button', { name: /양도$/ })).not.toBeInTheDocument()
    expect(screen.getByRole('button', { name: '그룹 떠나기' })).toBeInTheDocument()
  })

  it('FE3-X15: OWNER 본인 행에는 제거·양도 버튼이 없다', async () => {
    // 근거: 정책 2.3 (OWNER는 제거할 수 없고, 자신에게는 양도하지 않는다)
    // given
    mockMembers(1)

    // when
    renderRoutes(routes, '/groups/1/members')

    // then
    const table = await screen.findByRole('table', { name: '멤버 목록' })
    expect(within(table).queryByRole('button', { name: '조상근 제거' })).not.toBeInTheDocument()
    expect(within(table).queryByRole('button', { name: '조상근에게 양도' })).not.toBeInTheDocument()
    expect(within(table).getByRole('button', { name: '김인계 제거' })).toBeInTheDocument()
    expect(within(table).getByRole('button', { name: '김인계에게 양도' })).toBeInTheDocument()
  })
})
