import { screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { http, HttpResponse } from 'msw'
import { describe, expect, it } from 'vitest'
import { routes } from '../app/routes'
import { problem } from '../test/api'
import { DELETION_URL, GROUP_URL, GROUPS_URL, groupDetail, mockSignedIn } from '../test/groupsApi'
import { setViewportWidth } from '../test/viewport'
import { renderRoutes } from '../test/render'
import { server } from '../test/server'

async function openDeleteDialog() {
  const user = userEvent.setup()
  await user.click(await screen.findByRole('button', { name: '그룹 삭제' }))
  const dialog = await screen.findByRole('dialog', { name: '그룹 삭제' })
  return { user, dialog }
}

function setup() {
  mockSignedIn()
  server.use(
    http.get(GROUP_URL, () => HttpResponse.json(groupDetail())),
    http.get(GROUPS_URL, () => HttpResponse.json({ items: [], nextCursor: null })),
  )
  return renderRoutes(routes, '/groups/1/settings')
}

describe('그룹 삭제 모달', () => {
  it('FE3-22: 이름이 다르면 삭제 버튼이 막혀 있고, 같게 입력하면 재확인과 함께 삭제되어 목록으로 이동한다', async () => {
    // 근거: 이슈 #58 FE3-22, 정책 2.6 (그룹 이름 확인 + 본인 재확인)
    // given
    let body: unknown
    server.use(
      http.post(DELETION_URL, async ({ request }) => {
        body = await request.json()
        return new HttpResponse(null, { status: 204 })
      }),
    )
    const { router } = setup()
    const { user, dialog } = await openDeleteDialog()
    const submit = within(dialog).getByRole('button', { name: '삭제 확정' })

    // when: 다른 이름
    await user.type(within(dialog).getByLabelText('그룹 이름 입력'), '재무')
    await user.type(within(dialog).getByLabelText('비밀번호'), 'password123')

    // then: 제출할 수 없다
    expect(submit).toBeDisabled()

    // when: 같은 이름
    await user.type(within(dialog).getByLabelText('그룹 이름 입력'), '팀')
    expect(submit).toBeEnabled()
    await user.click(submit)

    // then
    expect(await screen.findByRole('heading', { name: '그룹' })).toBeInTheDocument()
    expect(router.state.location.pathname).toBe('/groups')
    expect(body).toEqual({ confirmName: '재무팀', reauth: { password: 'password123' } })
  })

  it('FE3-22: 서버가 400 GROUP_NAME_MISMATCH로 거절하면 이름 불일치 문구를 창 안에 보이고 삭제하지 않는다', async () => {
    // 근거: 이슈 #58 FE3-22 (이슈는 409로 적었으나 openapi는 400. 코드로 매핑하므로 상태와 무관), 정책 2.6
    // given
    server.use(http.post(DELETION_URL, () => problem(400, 'GROUP_NAME_MISMATCH', '이름 불일치')))
    const { router } = setup()
    const { user, dialog } = await openDeleteDialog()

    // when
    await user.type(within(dialog).getByLabelText('그룹 이름 입력'), '재무팀')
    await user.type(within(dialog).getByLabelText('비밀번호'), 'password123')
    await user.click(within(dialog).getByRole('button', { name: '삭제 확정' }))

    // then
    expect(await within(dialog).findByRole('alert')).toHaveTextContent('그룹 이름이 일치하지 않습니다.')
    expect(router.state.location.pathname).toBe('/groups/1/settings')
  })

  it('FE3-23: 진행 중인 인계가 있어 409 HANDOVER_IN_PROGRESS이면 인계 안내를 보이고 삭제하지 않는다', async () => {
    // 근거: 이슈 #58 FE3-23, 정책 2.6
    // given
    server.use(http.post(DELETION_URL, () => problem(409, 'HANDOVER_IN_PROGRESS', '인계 진행 중')))
    const { router } = setup()
    const { user, dialog } = await openDeleteDialog()

    // when
    await user.type(within(dialog).getByLabelText('그룹 이름 입력'), '재무팀')
    await user.type(within(dialog).getByLabelText('비밀번호'), 'password123')
    await user.click(within(dialog).getByRole('button', { name: '삭제 확정' }))

    // then
    expect(await within(dialog).findByRole('alert')).toHaveTextContent('인계가 진행 중이라 변경할 수 없습니다.')
    expect(router.state.location.pathname).toBe('/groups/1/settings')
  })

  it('FE3-X4: 재확인에 실패하면(400 REAUTH_FAILED) 창 안에 오류를 보이고 삭제하지 않는다', async () => {
    // 근거: openapi POST /groups/{id}/deletion 400 REAUTH_FAILED, 명세에 없는 실패 경로를 더함
    // given
    server.use(http.post(DELETION_URL, () => problem(400, 'REAUTH_FAILED', '재확인 실패')))
    setup()
    const { user, dialog } = await openDeleteDialog()

    // when
    await user.type(within(dialog).getByLabelText('그룹 이름 입력'), '재무팀')
    await user.type(within(dialog).getByLabelText('비밀번호'), 'wrong-password')
    await user.click(within(dialog).getByRole('button', { name: '삭제 확정' }))

    // then
    expect(await within(dialog).findByRole('alert')).toHaveTextContent('본인 확인에 실패했습니다.')
  })

  it('FE3-X5: 2단계 인증을 켠 OWNER는 비밀번호 대신 인증 코드로 재확인한다', async () => {
    // 근거: 정책 7.5 제2항
    // given
    mockSignedIn({ twoFactorEnabled: true })
    let body: unknown
    server.use(
      http.get(GROUP_URL, () => HttpResponse.json(groupDetail())),
      http.get(GROUPS_URL, () => HttpResponse.json({ items: [], nextCursor: null })),
      http.post(DELETION_URL, async ({ request }) => {
        body = await request.json()
        return new HttpResponse(null, { status: 204 })
      }),
    )
    renderRoutes(routes, '/groups/1/settings')
    const { user, dialog } = await openDeleteDialog()

    // when
    expect(within(dialog).queryByLabelText('비밀번호')).not.toBeInTheDocument()
    await user.type(within(dialog).getByLabelText('그룹 이름 입력'), '재무팀')
    await user.type(within(dialog).getByLabelText('인증 코드'), '123456')
    await user.click(within(dialog).getByRole('button', { name: '삭제 확정' }))

    // then
    expect(await screen.findByRole('heading', { name: '그룹' })).toBeInTheDocument()
    expect(body).toEqual({ confirmName: '재무팀', reauth: { code: '123456' } })
  })

  it('FE3-X6: 모바일 폭에서는 삭제 화면 대신 PC 안내를 보여 준다', async () => {
    // 근거: 이슈 #58 화면 설계 "그룹 삭제는 PC 안내(MobileEditGuard)"
    // given
    setViewportWidth(500)

    // when
    setup()

    // then
    expect(await screen.findByRole('heading', { name: 'PC에서 편집할 수 있어요' })).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: '그룹 삭제' })).not.toBeInTheDocument()
  })

  it('FE3-X7: 일반 멤버가 설정 화면에 들어가면 삭제 버튼 없이 OWNER만 쓸 수 있다는 안내를 보인다', async () => {
    // 근거: 정책 2.6 (삭제는 OWNER), 이슈 #58 화면 설계. 서버가 막기 전에 화면에서도 숨긴다
    // given
    mockSignedIn()
    server.use(http.get(GROUP_URL, () => HttpResponse.json(groupDetail({ owner: { id: 2, name: '김인계' } }))))

    // when
    renderRoutes(routes, '/groups/1/settings')

    // then
    expect(await screen.findByText('그룹 설정은 OWNER만 바꿀 수 있어요.')).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: '그룹 삭제' })).not.toBeInTheDocument()
  })
})
