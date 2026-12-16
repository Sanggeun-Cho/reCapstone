import { Link } from 'react-router'
import { NewPasswordForm } from './NewPasswordForm'

/** 재설정 메일의 링크로 새 비밀번호를 정한다. 메일 링크는 /reset-password, 화면 경로는 /password-reset/confirm이라 둘 다 이 화면을 연다. */
export function PasswordResetConfirmPage() {
  return (
    <NewPasswordForm
      title="새 비밀번호 설정"
      endpoint="/auth/password-reset/confirm"
      submitLabel="비밀번호 바꾸기"
      doneNotice="비밀번호를 바꿨어요. 새 비밀번호로 로그인해 주세요."
      invalidTokenAction={
        <p className="auth-card__links">
          <Link to="/password-reset">재설정 메일 다시 받기</Link>
        </p>
      }
    />
  )
}
