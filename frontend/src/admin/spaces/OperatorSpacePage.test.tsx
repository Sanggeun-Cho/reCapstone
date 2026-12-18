import { screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { http, HttpResponse } from 'msw'
import { describe, expect, it } from 'vitest'
import { routes } from '../../app/routes'
import {
  GROUP_URL,
  groupDetail,
  mockOperator,
  NO_CONTENT,
  pageOf,
  record,
  ref,
  SPACE_ASSIGNEE_URL,
  SPACE_CHANGES_URL,
  SPACE_HANDOVERS_URL,
  SPACE_RESTORE_URL,
  SPACE_URL,
  spaceDetail,
  unassignedSpace,
  type SpaceDetail,
} from '../../test/adminApi'
import { submitAction } from '../../test/adminUi'
import { problem } from '../../test/api'
import { renderRoutes } from '../../test/render'
import { server } from '../../test/server'

const ACTION = { reason: '약관 위반 신고', reauth: { code: '123456' } }

/** 스페이스 상세와 그 화면이 함께 부르는 조회(담당자 변경 이력, 인계 기록, 그룹 멤버)를 등록하고 연다. */
function openSpace(initial: SpaceDetail = spaceDetail()) {
  const state = { detail: initial }
  mockOperator()
  server.use(
    http.get(SPACE_URL, () => HttpResponse.json(state.detail)),
    http.get(GROUP_URL, () => HttpResponse.json(groupDetail())),
    http.get(SPACE_CHANGES_URL, () =>
      HttpResponse.json(pageOf([{ id: 1, type: 'INITIAL', to: ref(7, '김인계'), reason: '초기 설정', occurredAt: '2026-11-01T00:00:00Z' }])),
    ),
    http.get(SPACE_HANDOVERS_URL, () =>
      HttpResponse.json(
        pageOf([{ id: 9, status: 'RECEIVER_TURN', assignor: ref(7, '김인계'), receiver: ref(8, '박인수'), startedAt: '2026-12-15T00:00:00Z', expiresAt: '2026-12-29T00:00:00Z' }]),
      ),
    ),
  )
  renderRoutes(routes, `/admin/spaces/${initial.id}`)
  return state
}

const info = async () => within(await screen.findByLabelText('스페이스 정보'))

describe('운영자 스페이스 상세', () => {
  it('FE9-17: 보관 중인 스페이스를 복구하면 상태가 사용 중으로 바뀐다', async () => {
    // 근거: 이슈 #64 FE9-17, 정책 10.7 제3항
    // given
    const archived = spaceDetail({ deletedAt: '2026-12-10T00:00:00Z', restoreDeadline: '2027-01-09T00:00:00Z' })
    const state = openSpace(archived)
    const calls = record('post', SPACE_RESTORE_URL, () => {
      state.detail = spaceDetail()
      return NO_CONTENT()
    })
    expect(await screen.findByText('보관 중')).toBeInTheDocument()

    // when
    await userEvent.click(screen.getByRole('button', { name: '스페이스 복구' }))
    await submitAction('스페이스 복구', '복구')

    // then
    expect(await screen.findByText('사용 중')).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: '스페이스 복구' })).not.toBeInTheDocument()
    expect(calls[0]?.params.spaceId).toBe('5')
    expect(calls[0]?.body).toEqual(ACTION)
  })

  it('FE9-17: 그룹이 보관 중이면(GROUP_ARCHIVED) 그룹을 먼저 복구하라는 안내와 그룹 링크를 보인다', async () => {
    // 근거: 이슈 #64 FE9-17 "GROUP_ARCHIVED면 그룹 먼저 복구 안내", 정책 10.7 제3항
    // given
    openSpace(
      spaceDetail({
        deletedAt: '2026-12-10T00:00:00Z',
        restoreDeadline: '2027-01-09T00:00:00Z',
        group: { id: 3, name: '재무팀', deletedAt: '2026-12-10T00:00:00Z' },
      }),
    )
    record('post', SPACE_RESTORE_URL, () => problem(409, 'GROUP_ARCHIVED', '그룹 보관 중'))
    await screen.findByText('보관 중')

    // when
    await userEvent.click(screen.getByRole('button', { name: '스페이스 복구' }))
    const dialog = await submitAction('스페이스 복구', '복구')

    // then
    expect(await within(dialog).findByRole('alert')).toHaveTextContent('그룹을 먼저 복구해 주세요.')
    expect((await info()).getByRole('link', { name: '재무팀' })).toHaveAttribute('href', '/admin/groups/3')
  })

  it('FE9-17: 복구 기한이 지났으면(RESTORE_PERIOD_ENDED) 문구를 보인다', async () => {
    // 근거: 이슈 #64 FE9-16 과 같은 복구 오류 (명세에 없는 실패 경로를 더함), 정책 10.7 제3항
    // given
    openSpace(spaceDetail({ deletedAt: '2026-10-01T00:00:00Z', restoreDeadline: '2026-10-31T00:00:00Z' }))
    record('post', SPACE_RESTORE_URL, () => problem(409, 'RESTORE_PERIOD_ENDED', '기한 지남'))
    await screen.findByText('보관 중')

    // when
    await userEvent.click(screen.getByRole('button', { name: '스페이스 복구' }))
    const dialog = await submitAction('스페이스 복구', '복구')

    // then
    expect(await within(dialog).findByRole('alert')).toHaveTextContent('보관 기간(30일)이 지나 복구할 수 없습니다.')
  })

  it('FE9-18: 그룹 멤버를 골라 담당자로 지정하면 userId를 보내고 담당자가 바뀐다', async () => {
    // 근거: 이슈 #64 FE9-18, 정책 10.7 제5항
    // given
    const state = openSpace()
    const calls = record('put', SPACE_ASSIGNEE_URL, () => {
      state.detail = spaceDetail({ assignee: ref(8, '박인수') })
      return HttpResponse.json({ id: 5, name: '월말 정산', assignee: { id: 8, name: '박인수' } })
    })
    expect(await (await info()).findByText('김인계')).toBeInTheDocument()

    // when
    await userEvent.selectOptions(await screen.findByLabelText('새 담당자'), '8')
    await userEvent.click(screen.getByRole('button', { name: '담당자 지정' }))
    await submitAction('담당자 지정', '지정')

    // then
    expect(await (await info()).findByText('박인수')).toBeInTheDocument()
    expect(calls[0]?.params.spaceId).toBe('5')
    expect(calls[0]?.body).toEqual({ userId: 8, ...ACTION })
  })

  it('FE9-18: 담당자 비우기는 userId 없이 호출한다', async () => {
    // 근거: 이슈 #64 FE9-18 "userId 유무로 호출", 정책 10.7 제5항 (null이면 비운다)
    // given
    const state = openSpace()
    const calls = record('put', SPACE_ASSIGNEE_URL, () => {
      state.detail = unassignedSpace()
      return HttpResponse.json({ id: 5, name: '월말 정산' })
    })
    await (await info()).findByText('김인계')

    // when
    await userEvent.click(screen.getByRole('button', { name: '담당자 비우기' }))
    await submitAction('담당자 비우기', '비우기')

    // then
    expect(await (await info()).findByText('담당자 없음')).toBeInTheDocument()
    expect(calls[0]?.body).toEqual(ACTION)
    expect(calls[0]?.body).not.toHaveProperty('userId')
    expect(screen.queryByRole('button', { name: '담당자 비우기' })).not.toBeInTheDocument()
  })

  it('FE9-18: 그룹 멤버가 아니면(NOT_GROUP_MEMBER) 모달 안에 문구를 보인다', async () => {
    // 근거: 이슈 #64 FE9-18 (명세에 없는 실패 경로를 더함), 정책 10.7 제5항
    // given
    openSpace()
    record('put', SPACE_ASSIGNEE_URL, () => problem(409, 'NOT_GROUP_MEMBER', '멤버 아님'))

    // when
    await userEvent.selectOptions(await screen.findByLabelText('새 담당자'), '8')
    await userEvent.click(screen.getByRole('button', { name: '담당자 지정' }))
    const dialog = await submitAction('담당자 지정', '지정')

    // then
    expect(await within(dialog).findByRole('alert')).toHaveTextContent('그룹 멤버만 지정할 수 있습니다.')
  })

  it('FE9-18: 담당자 변경 이력과 인계 기록, 지워진 대화 기록 링크를 보여 준다', async () => {
    // 근거: 이슈 #64 범위 `/admin/spaces/:spaceId` "담당자 변경 이력" (명세에 없는 확인을 더함), 정책 10.6
    // given
    openSpace()

    // then
    const changes = within(await screen.findByRole('table', { name: '담당자 변경 이력' }))
    expect(changes.getByText('최초 지정')).toBeInTheDocument()
    expect(changes.getByText('초기 설정')).toBeInTheDocument()
    const handovers = within(await screen.findByRole('table', { name: '인계 기록' }))
    expect(handovers.getByRole('link', { name: '#9' })).toHaveAttribute('href', '/admin/handovers/9')
    expect(screen.getByRole('link', { name: '지워진 대화 기록' })).toHaveAttribute('href', '/admin/spaces/5/chat-archives')
  })
})
