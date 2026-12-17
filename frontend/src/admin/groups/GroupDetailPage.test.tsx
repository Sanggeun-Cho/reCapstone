import { screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { http, HttpResponse } from 'msw'
import { describe, expect, it } from 'vitest'
import { routes } from '../../app/routes'
import {
  archivedGroup,
  GROUP_HISTORY_URL,
  GROUP_RESTORE_URL,
  GROUP_URL,
  groupDetail,
  mockOperator,
  NO_CONTENT,
  pageOf,
  record,
  ref,
  type GroupDetail,
} from '../../test/adminApi'
import { submitAction } from '../../test/adminUi'
import { problem } from '../../test/api'
import { renderRoutes } from '../../test/render'
import { server } from '../../test/server'

function openGroup(initial: GroupDetail) {
  const state = { detail: initial }
  mockOperator()
  server.use(
    http.get(GROUP_URL, () => HttpResponse.json(state.detail)),
    http.get(GROUP_HISTORY_URL, () =>
      HttpResponse.json(
        pageOf([
          { type: 'JOINED', user: ref(8, '박인수'), actor: ref(7, '김인계'), occurredAt: '2026-11-02T00:00:00Z' },
          { type: 'LEFT', user: ref(9, '최퇴사', true), actor: ref(9, '최퇴사', true), occurredAt: '2026-11-20T00:00:00Z' },
        ]),
      ),
    ),
  )
  renderRoutes(routes, `/admin/groups/${initial.id}`)
  return state
}

const ACTION_BODY = { reason: '약관 위반 신고', reauth: { code: '123456' } }

describe('그룹 상세', () => {
  it('FE9-15: 보관 중인 그룹을 복구하면 상태가 사용 중으로 바뀐다', async () => {
    // 근거: 이슈 #64 FE9-15, 정책 10.7 제2항, 2.6
    // given
    const state = openGroup(archivedGroup())
    const calls = record('post', GROUP_RESTORE_URL, () => {
      state.detail = groupDetail()
      return NO_CONTENT()
    })
    expect(await screen.findByText('보관 중')).toBeInTheDocument()
    expect(screen.getByText('복구 기한')).toBeInTheDocument()

    // when
    await userEvent.click(screen.getByRole('button', { name: '그룹 복구' }))
    await submitAction('그룹 복구', '복구')

    // then
    expect(await screen.findByText('사용 중')).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: '그룹 복구' })).not.toBeInTheDocument()
    expect(calls[0]?.params.groupId).toBe('3')
    expect(calls[0]?.body).toEqual(ACTION_BODY)
  })

  it.each([
    ['RESTORE_PERIOD_ENDED', '보관 기간(30일)이 지나 복구할 수 없습니다.'],
    ['RESTORE_OWNER_WITHDRAWN', '보관 중에 OWNER가 탈퇴한 그룹은 복구할 수 없습니다.'],
    ['NOT_ARCHIVED', '보관 중인 대상이 아니어서 복구할 수 없습니다.'],
  ])('FE9-16: 복구할 수 없으면(%s) 이유별 문구를 보인다', async (code, message) => {
    // 근거: 이슈 #64 FE9-16, 정책 10.7 제2항 (보관 30일, OWNER 탈퇴, 보관 중이 아님)
    // given
    openGroup(archivedGroup())
    record('post', GROUP_RESTORE_URL, () => problem(409, code, '복구 불가'))
    await screen.findByText('보관 중')

    // when
    await userEvent.click(screen.getByRole('button', { name: '그룹 복구' }))
    const dialog = await submitAction('그룹 복구', '복구')

    // then
    expect(await within(dialog).findByRole('alert')).toHaveTextContent(message)
  })

  it('FE9-15: 사용 중인 그룹에는 복구 버튼이 없고 멤버·스페이스·멤버 이력을 보여 준다', async () => {
    // 근거: 이슈 #64 범위 `/admin/groups/:groupId` "상세, 멤버 이력" (명세에 없는 확인을 더함), 정책 10.6
    // given
    openGroup(groupDetail())

    // then
    expect(await screen.findByRole('heading', { name: '재무팀' })).toBeInTheDocument()
    expect(screen.getByText('사용 중')).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: '그룹 복구' })).not.toBeInTheDocument()
    const members = within(screen.getByRole('table', { name: '멤버' }))
    expect(members.getByText('박인수')).toBeInTheDocument()
    expect(members.getByText('park@example.com')).toBeInTheDocument()
    const spaces = within(screen.getByRole('table', { name: '스페이스' }))
    expect(spaces.getByRole('link', { name: '월말 정산' })).toHaveAttribute('href', '/admin/spaces/5')
    const history = within(await screen.findByRole('table', { name: '멤버 이력' }))
    expect(history.getByText('가입')).toBeInTheDocument()
    expect(history.getByText('최퇴사 (탈퇴)')).toBeInTheDocument()
  })
})
