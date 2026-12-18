import { NewPasswordForm } from '../reset/NewPasswordForm'

/** 운영자 추가 메일의 링크로 최초 비밀번호를 정한다(정책 10.2). 성공하면 운영자 로그인으로 간다. */
export function OperatorSetup() {
  return (
    <NewPasswordForm
      title="운영자 비밀번호 설정"
      endpoint="/auth/operator-setup"
      submitLabel="비밀번호 설정"
      doneNotice="비밀번호를 정했어요. 로그인한 뒤 2단계 인증을 등록해 주세요."
      loginPath="/admin/login"
    />
  )
}
