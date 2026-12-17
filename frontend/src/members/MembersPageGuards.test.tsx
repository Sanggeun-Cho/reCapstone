import { screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { http, HttpResponse } from 'msw'
import { describe, expect, it } from 'vitest'
import { routes } from '../app/routes'
import { problem } from '../test/api'
import {
  DELETION_URL,
  GROUP_URL,
  GROUPS_URL,
  LEAVE_URL,
  MEMBERS,
  MEMBERS_URL,
  groupDetail,
  member,
  mockSignedIn,
} from '../test/groupsApi'
import { renderRoutes } from '../test/render'
import { server } from '../test/server'

// Red 이후 코드 리뷰(Gemini·claude-review)에서 나온 지적을 되짚는 보강 케이스. 기존 테스트 파일은 바꾸지 않았다.

function mockAsMember() {
  mockSignedIn()
  server.use(
    http.get(GROUP_URL, () => HttpResponse.json(groupDetail({ owner: { id: 2, name: '김인계' } }))),
    http.get(MEMBERS_URL, () => HttpResponse.json(MEMBERS.map((m) => ({ ...m, owner: m.userId === 2 })))),
    http.get(GROUPS_URL, () => HttpResponse.json({ items: [], nextCursor: null })),
  )
}

describe('멤버 화면 보강 (코드 리뷰 반영)', () => {
  it('FE3-X21: 일반 멤버에게는 멤버 이력 링크가 없고, 주소로 들어오면 요청 없이 OWNER 전용 안내를 보인다', async () => {
    // 근거: 백엔드 GET /member-history는 OWNER 전용(Action.MANAGE). 이력 API 핸들러를 등록하지 않아 호출되면 실패한다
    // given
    mockAsMember()
    const { router } = renderRoutes(routes, '/groups/1/members')
    await screen.findByRole('table', { name: '멤버 목록' })

    // then: 링크가 없다
    expect(screen.queryByRole('link', { name: '멤버 이력' })).not.toBeInTheDocument()

    // when: 주소로 직접 들어간다
    await router.navigate('/groups/1/members/history')

    // then
    expect(await screen.findByText('멤버 이력은 OWNER만 볼 수 있어요.')).toBeInTheDocument()
    expect(screen.queryByRole('table', { name: '멤버 이력' })).not.toBeInTheDocument()
  })

  it('FE3-X22: 확인 창을 열면 위험 버튼이 아니라 취소 버튼에 포커스가 간다', async () => {
    // 근거: 제거·떠나기 확인 창에서 Enter로 바로 실행되는 사고를 막는다(접근성)
    // given
    mockAsMember()
    const user = userEvent.setup()
    renderRoutes(routes, '/groups/1/members')

    // when
    await user.click(await screen.findByRole('button', { name: '그룹 떠나기' }))

    // then
    const dialog = await screen.findByRole('dialog', { name: '그룹 떠나기' })
    expect(within(dialog).getByRole('button', { name: '취소' })).toHaveFocus()
  })

  it('FE3-X23: 멤버 목록에 이메일과 업무용 전화번호를 보이고, 없으면 "-"로 보인다', async () => {
    // 근거: 정책 2.3 제3항 (멤버는 다른 멤버의 이름·이메일·업무용 전화번호를 볼 수 있다)
    // given
    mockSignedIn()
    server.use(
      http.get(GROUP_URL, () => HttpResponse.json(groupDetail())),
      http.get(MEMBERS_URL, () =>
        HttpResponse.json([
          member(1, '조상근', { owner: true, email: 'sangeun@example.com', workPhone: '010-1234-5678' }),
          member(2, '김인계', { email: 'kim@example.com', workPhone: '' }),
        ]),
      ),
    )

    // when
    renderRoutes(routes, '/groups/1/members')

    // then
    const table = await screen.findByRole('table', { name: '멤버 목록' })
    const rows = within(table).getAllByRole('row').slice(1)
    expect(rows[0]).toHaveTextContent('sangeun@example.com')
    expect(rows[0]).toHaveTextContent('010-1234-5678')
    expect(rows[1]).toHaveTextContent('kim@example.com')
    expect(within(rows[1]!).getByText('-')).toBeInTheDocument()
  })

  it.each([
    ['떠난', 'leave'],
    ['삭제한', 'delete'],
  ])('FE3-X24: 그룹을 %s 직후 그 그룹을 다시 조회해 안내 화면이 깜박이지 않는다', async (_label, kind) => {
    // 근거: 화면을 목록으로 옮긴 뒤에 캐시를 정리해야 한다(옮기기 전에 무효화하면 404를 다시 받는다)
    // given
    mockSignedIn()
    let gone = false
    let groupRequestsAfterGone = 0
    server.use(
      http.get(GROUP_URL, () => {
        if (gone) {
          groupRequestsAfterGone += 1
          return problem(404, 'NOT_FOUND', '없음')
        }
        return HttpResponse.json(groupDetail({ owner: kind === 'delete' ? { id: 1, name: '조상근' } : { id: 2, name: '김인계' } }))
      }),
      http.get(MEMBERS_URL, () => HttpResponse.json(MEMBERS)),
      http.get(GROUPS_URL, () => HttpResponse.json({ items: [], nextCursor: null })),
      http.delete(LEAVE_URL, () => {
        gone = true
        return new HttpResponse(null, { status: 204 })
      }),
      http.post(DELETION_URL, () => {
        gone = true
        return new HttpResponse(null, { status: 204 })
      }),
    )
    const user = userEvent.setup()
    renderRoutes(routes, kind === 'delete' ? '/groups/1/settings' : '/groups/1/members')

    // when
    if (kind === 'delete') {
      await user.click(await screen.findByRole('button', { name: '그룹 삭제' }))
      const dialog = await screen.findByRole('dialog', { name: '그룹 삭제' })
      await user.type(within(dialog).getByLabelText('그룹 이름 입력'), '재무팀')
      await user.type(within(dialog).getByLabelText('비밀번호'), 'password123')
      await user.click(within(dialog).getByRole('button', { name: '삭제 확정' }))
    } else {
      await user.click(await screen.findByRole('button', { name: '그룹 떠나기' }))
      const dialog = await screen.findByRole('dialog', { name: '그룹 떠나기' })
      await user.click(within(dialog).getByRole('button', { name: '떠나기' }))
    }

    // then
    expect(await screen.findByRole('heading', { name: '그룹' })).toBeInTheDocument()
    expect(screen.queryByRole('heading', { name: '이 그룹을 볼 수 없어요' })).not.toBeInTheDocument()
    expect(groupRequestsAfterGone).toBe(0)
  })
})
