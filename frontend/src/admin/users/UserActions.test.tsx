import { screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { http, HttpResponse } from 'msw'
import { describe, expect, it } from 'vitest'
import { routes } from '../../app/routes'
import {
  mockOperator,
  NO_CONTENT,
  RELEASE_URL,
  record,
  SUSPENSION_URL,
  TWO_FACTOR_RESET_URL,
  userDetail,
  USER_URL,
  type UserDetail,
} from '../../test/adminApi'
import { submitAction } from '../../test/adminUi'
import { problem } from '../../test/api'
import { renderRoutes } from '../../test/render'
import { server } from '../../test/server'

/** 회원 상세를 열어 둔다. detail을 바꾸면 다음 조회부터 바뀐 값이 나간다. */
function openUser(initial: UserDetail = userDetail()) {
  const state = { detail: initial }
  mockOperator()
  server.use(http.get(USER_URL, () => HttpResponse.json(state.detail)))
  renderRoutes(routes, `/admin/users/${initial.id}`)
  return state
}

const ACTION_BODY = { reason: '약관 위반 신고', reauth: { code: '123456' } }

describe('회원 상세의 운영 작업', () => {
  it('FE9-10: 사유와 재확인 코드를 넣어 정지하면 상태가 정지로 바뀐다', async () => {
    // 근거: 이슈 #64 FE9-10, 정책 10.7, 10.8
    // given
    const state = openUser()
    const calls = record('post', SUSPENSION_URL, () => {
      state.detail = userDetail({ suspended: true, suspendedAt: '2026-12-18T00:00:00Z' })
      return NO_CONTENT()
    })
    expect(await screen.findByRole('heading', { name: '김인계' })).toBeInTheDocument()
    expect(screen.getByText('정상')).toBeInTheDocument()

    // when
    await userEvent.click(screen.getByRole('button', { name: '정지' }))
    await submitAction('회원 정지', '정지')

    // then
    expect(await screen.findByText('정지됨')).toBeInTheDocument()
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument()
    expect(screen.getByRole('button', { name: '정지 해제' })).toBeInTheDocument()
    expect(calls[0]?.params.userId).toBe('7')
    expect(calls[0]?.body).toEqual(ACTION_BODY)
  })

  it('FE9-10: 정지 해제를 하면 상태가 정상으로 돌아온다', async () => {
    // 근거: 이슈 #64 화면 확인 흐름 3, 정책 10.8
    // given
    const state = openUser(userDetail({ suspended: true, suspendedAt: '2026-12-18T00:00:00Z' }))
    const calls = record('post', RELEASE_URL, () => {
      state.detail = userDetail()
      return NO_CONTENT()
    })
    await screen.findByText('정지됨')

    // when
    await userEvent.click(screen.getByRole('button', { name: '정지 해제' }))
    await submitAction('정지 해제', '해제')

    // then
    expect(await screen.findByText('정상')).toBeInTheDocument()
    expect(screen.getByRole('button', { name: '정지' })).toBeInTheDocument()
    expect(calls[0]?.body).toEqual(ACTION_BODY)
  })

  it('FE9-11: 이미 정지된 계정을 정지하면(ALREADY_SUSPENDED) 모달 안에 문구를 보인다', async () => {
    // 근거: 이슈 #64 FE9-11, 정책 10.8
    // given
    openUser()
    record('post', SUSPENSION_URL, () => problem(409, 'ALREADY_SUSPENDED', '이미 정지'))
    await screen.findByRole('heading', { name: '김인계' })

    // when
    await userEvent.click(screen.getByRole('button', { name: '정지' }))
    const dialog = await submitAction('회원 정지', '정지')

    // then
    expect(await within(dialog).findByRole('alert')).toHaveTextContent('이미 정지된 계정입니다.')
  })

  it('FE9-11: 정지되지 않은 계정을 해제하면(NOT_SUSPENDED) 모달 안에 문구를 보인다', async () => {
    // 근거: 이슈 #64 FE9-11, 정책 10.8
    // given
    openUser(userDetail({ suspended: true }))
    record('post', RELEASE_URL, () => problem(409, 'NOT_SUSPENDED', '정지 아님'))
    await screen.findByText('정지됨')

    // when
    await userEvent.click(screen.getByRole('button', { name: '정지 해제' }))
    const dialog = await submitAction('정지 해제', '해제')

    // then
    expect(await within(dialog).findByRole('alert')).toHaveTextContent('정지된 계정이 아닙니다.')
  })

  it('FE9-13: 본인 계정을 정지하려 하면(OPERATOR_SELF_TARGET) 문구를 보인다', async () => {
    // 근거: 이슈 #64 FE9-13, 정책 10.8 (자기 계정은 안 된다)
    // given
    openUser(userDetail({ id: 1, name: '운영자', role: 'OPERATOR' }))
    record('post', SUSPENSION_URL, () => problem(409, 'OPERATOR_SELF_TARGET', '본인 대상'))
    await screen.findByRole('heading', { name: '운영자' })

    // when
    await userEvent.click(screen.getByRole('button', { name: '정지' }))
    const dialog = await submitAction('회원 정지', '정지')

    // then
    expect(await within(dialog).findByRole('alert')).toHaveTextContent('자기 계정에는 할 수 없는 작업입니다.')
  })

  it('FE9-14: 2단계 인증을 초기화하면 성공 안내를 보인다', async () => {
    // 근거: 이슈 #64 FE9-14, 정책 10.7 제6항·제7항
    // given
    openUser()
    const calls = record('post', TWO_FACTOR_RESET_URL, NO_CONTENT)
    await screen.findByRole('heading', { name: '김인계' })

    // when
    await userEvent.click(screen.getByRole('button', { name: '2단계 인증 초기화' }))
    await submitAction('2단계 인증 초기화', '초기화')

    // then
    expect(await screen.findByText('2단계 인증을 초기화했어요.')).toBeInTheDocument()
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument()
    expect(calls[0]?.body).toEqual(ACTION_BODY)
  })

  it('FE9-14: 2단계 인증을 켜지 않은 회원에게는 초기화 버튼이 없다', async () => {
    // 근거: 이슈 #64 화면 설계 (명세에 없는 경계를 더함), 백엔드 `TWO_FACTOR_NOT_ENABLED`
    // given
    openUser(userDetail({ twoFactorEnabled: false }))

    // then
    await screen.findByRole('heading', { name: '김인계' })
    expect(screen.queryByRole('button', { name: '2단계 인증 초기화' })).not.toBeInTheDocument()
  })
})
