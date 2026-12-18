import { screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { http, HttpResponse } from 'msw'
import { describe, expect, it } from 'vitest'
import { routes } from '../../app/routes'
import { mockOperator, SUSPENSION_URL, record, userDetail, USER_URL } from '../../test/adminApi'
import { submitAction } from '../../test/adminUi'
import { problem } from '../../test/api'
import { renderRoutes } from '../../test/render'
import { server } from '../../test/server'

// 공용 운영 변경 모달은 회원 정지(/admin/users/:id)로 열어 확인한다.
async function openSuspendModal() {
  mockOperator()
  server.use(http.get(USER_URL, () => HttpResponse.json(userDetail())))
  renderRoutes(routes, '/admin/users/7')
  await userEvent.click(await screen.findByRole('button', { name: '정지' }))
  return screen.findByRole('dialog', { name: '회원 정지' })
}

describe('운영 변경 모달', () => {
  it('FE9-12: 사유가 비어 있으면 필드 오류를 보이고 서버를 호출하지 않는다', async () => {
    // 근거: 이슈 #64 FE9-12, 정책 10.7 제1항 (사유 필수)
    // given
    const calls = record('post', SUSPENSION_URL, () => problem(500, 'INTERNAL_ERROR'))
    await openSuspendModal()

    // when
    const dialog = await submitAction('회원 정지', '정지', { reason: '' })

    // then
    expect(await within(dialog).findByText('사유를 입력해 주세요.')).toBeInTheDocument()
    expect(within(dialog).getByLabelText('사유')).toBeInvalid()
    expect(calls).toHaveLength(0)
  })

  it('FE9-12: 인증 코드가 비어 있어도 필드 오류를 보이고 서버를 호출하지 않는다', async () => {
    // 근거: 이슈 #64 FE9-12 (명세에 없는 경계를 더함), 정책 10.2 제5항 (재확인 필수)
    // given
    const calls = record('post', SUSPENSION_URL, () => problem(500, 'INTERNAL_ERROR'))
    await openSuspendModal()

    // when
    const dialog = await submitAction('회원 정지', '정지', { code: '' })

    // then
    expect(await within(dialog).findByText('인증 코드를 입력해 주세요.')).toBeInTheDocument()
    expect(calls).toHaveLength(0)
  })

  it('FE9-12: 모달에는 운영 기록에 남는다는 안내가 있고 취소하면 닫힌다', async () => {
    // 근거: 이슈 #64 화면 설계 "작업은 운영 기록에 남는다는 문구"
    // given
    const dialog = await openSuspendModal()
    expect(within(dialog).getByText('이 작업은 운영 기록에 남습니다.')).toBeInTheDocument()

    // when
    await userEvent.click(within(dialog).getByRole('button', { name: '취소' }))

    // then
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument()
  })

  it('FE9-25: 재확인에 실패하면(REAUTH_FAILED) 문구를 보이고 모달을 닫지 않는다', async () => {
    // 근거: 이슈 #64 FE9-25, 정책 10.2 제5항
    // given
    record('post', SUSPENSION_URL, () => problem(403, 'REAUTH_FAILED', '재확인 실패'))
    await openSuspendModal()

    // when
    const dialog = await submitAction('회원 정지', '정지', { code: '000000' })

    // then
    expect(await within(dialog).findByRole('alert')).toHaveTextContent('본인 확인에 실패했습니다.')
    expect(screen.getByRole('dialog', { name: '회원 정지' })).toBeInTheDocument()
    expect(within(dialog).getByLabelText('인증 코드')).toHaveValue('')
    expect(within(dialog).getByLabelText('사유')).toHaveValue('약관 위반 신고')
  })

  it('FE9-25: 계정이 잠겼으면(423) 잠금 안내와 해제 시각을 보인다', async () => {
    // 근거: 이슈 #64 FE9-25, 정책 7.5 (재확인 실패 잠금)
    // given
    record('post', SUSPENSION_URL, () => problem(423, 'ACCOUNT_LOCKED', '잠김', { unlockAt: '2026-12-18T05:00:00Z' }))
    await openSuspendModal()

    // when
    const dialog = await submitAction('회원 정지', '정지')

    // then
    expect(await within(dialog).findByRole('alert')).toHaveTextContent('계정이 잠겼습니다')
    expect(within(dialog).getByRole('alert')).toHaveTextContent('잠금 해제: 2026-12-18 14:00')
  })
})
