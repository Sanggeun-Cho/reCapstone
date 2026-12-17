import { screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { HttpResponse } from 'msw'
import { describe, expect, it } from 'vitest'
import { routes } from '../../app/routes'
import { mockOperator, OPERATORS_URL, record } from '../../test/adminApi'
import { submitAction } from '../../test/adminUi'
import { problem } from '../../test/api'
import { renderRoutes } from '../../test/render'

async function fillAndOpen(email = 'new.op@example.com', name = '신규운영') {
  const user = userEvent.setup()
  await user.type(await screen.findByLabelText('이메일'), email)
  await user.type(screen.getByLabelText('이름'), name)
  await user.click(screen.getByRole('button', { name: '운영자 추가' }))
}

describe('운영자 추가', () => {
  it('FE9-24: 정보·사유·재확인을 보내 201을 받으면 비밀번호 설정 링크를 보냈다는 안내를 보인다', async () => {
    // 근거: 이슈 #64 FE9-24, 정책 10.3 (24시간 유효한 비밀번호 설정 링크 발송)
    // given
    mockOperator()
    const calls = record('post', OPERATORS_URL, () =>
      HttpResponse.json({ id: 20, email: 'new.op@example.com', name: '신규운영', role: 'OPERATOR', status: 'PENDING' }, { status: 201 }),
    )
    renderRoutes(routes, '/admin/operators')

    // when
    await fillAndOpen()
    await submitAction('운영자 추가', '추가')

    // then
    expect(await screen.findByText(/new\.op@example\.com/, { selector: '[role="status"]' })).toHaveTextContent('비밀번호 설정 링크를 보냈어요')
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument()
    expect(calls[0]?.body).toEqual({
      email: 'new.op@example.com',
      name: '신규운영',
      reason: '약관 위반 신고',
      reauth: { code: '123456' },
    })
    // 입력 칸은 비워 다음 추가를 준비한다
    expect(screen.getByLabelText('이메일')).toHaveValue('')
  })

  it('FE9-24: 이미 쓰는 이메일이면(409 OPERATOR_EMAIL_IN_USE) 모달 안에 문구를 보인다', async () => {
    // 근거: 이슈 #64 FE9-24, 정책 10.3
    // given
    mockOperator()
    record('post', OPERATORS_URL, () => problem(409, 'OPERATOR_EMAIL_IN_USE', '이메일 사용 중'))
    renderRoutes(routes, '/admin/operators')

    // when
    await fillAndOpen('dup@example.com')
    const dialog = await submitAction('운영자 추가', '추가')

    // then
    expect(await within(dialog).findByRole('alert')).toHaveTextContent('이미 다른 계정이 쓰고 있는 이메일입니다.')
    expect(screen.getByRole('dialog', { name: '운영자 추가' })).toBeInTheDocument()
  })

  it('FE9-24: 이메일이나 이름이 비어 있으면 모달을 열지 않고 필드 오류를 보인다', async () => {
    // 근거: 이슈 #64 FE9-24 (명세에 없는 경계를 더함), 백엔드 `AddReq`(@NotBlank @Email)
    // given
    mockOperator()
    renderRoutes(routes, '/admin/operators')

    // when
    await userEvent.click(await screen.findByRole('button', { name: '운영자 추가' }))

    // then
    expect(await screen.findByText('이메일을 입력해 주세요.')).toBeInTheDocument()
    expect(screen.getByText('이름을 입력해 주세요.')).toBeInTheDocument()
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument()
  })
})
