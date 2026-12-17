import { screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { http, HttpResponse } from 'msw'
import { describe, expect, it } from 'vitest'
import { routes } from '../app/routes'
import { problem } from '../test/api'
import { GROUP_URL, groupDetail, mockSignedIn } from '../test/groupsApi'
import { renderRoutes } from '../test/render'
import { server } from '../test/server'

describe('그룹 상세 화면', () => {
  it('FE3-05: OWNER가 이름을 수정하면 PATCH 뒤 제목이 바뀐다', async () => {
    // 근거: 이슈 #58 FE3-05
    // given
    mockSignedIn()
    let name = '재무팀'
    let body: unknown
    server.use(
      http.get(GROUP_URL, () => HttpResponse.json(groupDetail({ name }))),
      http.patch(GROUP_URL, async ({ request }) => {
        body = await request.json()
        name = (body as { name: string }).name
        return HttpResponse.json({ id: 1, name })
      }),
    )
    const user = userEvent.setup()
    renderRoutes(routes, '/groups/1')
    expect(await screen.findByRole('heading', { level: 1, name: '재무팀' })).toBeInTheDocument()

    // when
    await user.click(screen.getByRole('button', { name: '이름 수정' }))
    const input = screen.getByLabelText('그룹 이름')
    await user.clear(input)
    await user.type(input, '회계팀')
    await user.click(screen.getByRole('button', { name: '저장' }))

    // then
    expect(await screen.findByRole('heading', { level: 1, name: '회계팀' })).toBeInTheDocument()
    expect(body).toEqual({ name: '회계팀' })
    expect(screen.queryByLabelText('그룹 이름')).not.toBeInTheDocument()
  })

  it('FE3-06: 일반 멤버에게는 이름 수정·초대·삭제(설정) 진입이 보이지 않는다', async () => {
    // 근거: 이슈 #58 FE3-06 (내 역할은 GroupDetailRes.owner.id와 내 id를 비교해 정한다)
    // given
    mockSignedIn()
    server.use(http.get(GROUP_URL, () => HttpResponse.json(groupDetail({ owner: { id: 2, name: '김인계' } }))))

    // when
    renderRoutes(routes, '/groups/1')

    // then
    const menu = await screen.findByRole('navigation', { name: '그룹 메뉴' })
    expect(within(menu).getByRole('link', { name: '멤버' })).toBeInTheDocument()
    expect(within(menu).queryByRole('link', { name: '초대' })).not.toBeInTheDocument()
    expect(within(menu).queryByRole('link', { name: '설정' })).not.toBeInTheDocument()
    expect(screen.queryByRole('button', { name: '이름 수정' })).not.toBeInTheDocument()
    expect(screen.queryByRole('button', { name: /삭제/ })).not.toBeInTheDocument()
  })

  it('FE3-05: OWNER에게는 초대·설정 메뉴가 보인다', async () => {
    // 근거: 이슈 #58 화면 설계 "OWNER만 이름 수정·초대·제거·양도·삭제"
    // given
    mockSignedIn()
    server.use(http.get(GROUP_URL, () => HttpResponse.json(groupDetail())))

    // when
    renderRoutes(routes, '/groups/1')

    // then
    const menu = await screen.findByRole('navigation', { name: '그룹 메뉴' })
    expect(within(menu).getByRole('link', { name: '초대' })).toBeInTheDocument()
    expect(within(menu).getByRole('link', { name: '설정' })).toBeInTheDocument()
  })

  it.each([
    [404, 'NOT_FOUND'],
    [403, 'ACCESS_DENIED'],
  ])('FE3-07: 그룹이 없거나(404) 멤버가 아니면(403) %i 안내 화면을 보여 준다', async (status, code) => {
    // 근거: 이슈 #58 FE3-07
    // given
    mockSignedIn()
    server.use(http.get(GROUP_URL, () => problem(status, code, '조회 불가')))
    const user = userEvent.setup()
    const { router } = renderRoutes(routes, '/groups/99')

    // when
    const heading = await screen.findByRole('heading', { name: '이 그룹을 볼 수 없어요' })

    // then: 그룹 목록으로 돌아갈 길이 있다
    expect(heading).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: '이름 수정' })).not.toBeInTheDocument()
    await user.click(screen.getByRole('link', { name: '그룹 목록으로' }))
    expect(router.state.location.pathname).toBe('/groups')
  })

  it('FE3-X3: 이름 수정이 400이면 필드 오류를 보이고 수정 칸이 열려 있다', async () => {
    // 근거: openapi PATCH /groups/{id} 400 INVALID_INPUT, 명세에 없는 실패 경로를 더함
    // given
    mockSignedIn()
    server.use(
      http.get(GROUP_URL, () => HttpResponse.json(groupDetail())),
      http.patch(GROUP_URL, () =>
        problem(400, 'INVALID_INPUT', '입력값 오류', { errors: [{ field: 'name', message: '그룹 이름은 50자까지 쓸 수 있어요.' }] }),
      ),
    )
    const user = userEvent.setup()
    renderRoutes(routes, '/groups/1')

    // when
    await user.click(await screen.findByRole('button', { name: '이름 수정' }))
    await user.click(screen.getByRole('button', { name: '저장' }))

    // then
    expect(await screen.findByText('그룹 이름은 50자까지 쓸 수 있어요.')).toBeInTheDocument()
    expect(screen.getByRole('heading', { level: 1, name: '재무팀' })).toBeInTheDocument()
  })
})
