import { screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'

/**
 * 운영 변경 모달(공용 ActionModal)을 채워 제출한다. reason·code를 빈 문자열로 주면 그 칸은 비워 둔다.
 * 모달 제목(dialogName)과 확인 버튼 이름(confirmLabel)을 받는다.
 */
export async function submitAction(dialogName: string, confirmLabel: string, input: { reason?: string; code?: string } = {}) {
  const { reason = '약관 위반 신고', code = '123456' } = input
  const user = userEvent.setup()
  const dialog = await screen.findByRole('dialog', { name: dialogName })
  if (reason) await user.type(within(dialog).getByLabelText('사유'), reason)
  if (code) await user.type(within(dialog).getByLabelText('인증 코드'), code)
  await user.click(within(dialog).getByRole('button', { name: confirmLabel }))
  return dialog
}
