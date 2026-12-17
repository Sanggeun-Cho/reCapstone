import { useMutation } from '@tanstack/react-query'
import { useEffect, useRef, useState } from 'react'
import { Link, useLocation, useNavigate, useSearchParams } from 'react-router'
import { api } from '../api/client'
import { AuthCard } from '../components/AuthCard'
import { FormAlert, FormStatus } from '../components/Notices'
import { errorText } from '../lib/formErrors'
import { ResendVerificationForm } from './ResendVerificationForm'

/** 메일 링크(?token=)로 이메일을 인증한다. token 없이 오면 인증 메일 다시 받기 폼만 보인다. */
export function VerifyEmailPage() {
  const [params] = useSearchParams()
  const navigate = useNavigate()
  const location = useLocation()
  // token은 처음 한 번만 읽고 주소창에서는 지운다. 공백뿐이면 없는 것으로 본다
  const [token] = useState(() => params.get('token')?.trim() || null)
  useEffect(() => {
    if (params.has('token')) void navigate({ pathname: location.pathname }, { replace: true })
  }, [params, navigate, location.pathname])
  const initialEmail = typeof (location.state as { email?: unknown } | null)?.email === 'string' ? (location.state as { email: string }).email : ''
  const verify = useMutation({
    mutationFn: (value: string) => api.post('/auth/email-verification', { token: value }),
  })
  // token은 한 번만 쓸 수 있다. StrictMode가 효과를 두 번 돌려도 요청은 한 번만 보낸다.
  const requested = useRef<string | null>(null)
  const { mutate } = verify
  useEffect(() => {
    if (!token || requested.current === token) return
    requested.current = token
    mutate(token)
  }, [token, mutate])

  if (!token) {
    return (
      <AuthCard title="인증 메일 다시 받기">
        <p>가입한 이메일을 입력하면 인증 메일을 다시 보내 드려요.</p>
        <ResendVerificationForm initialEmail={initialEmail} />
        <p className="auth-card__links">
          <Link to="/login">로그인으로</Link>
        </p>
      </AuthCard>
    )
  }
  if (verify.isError) {
    return (
      <AuthCard title="이메일 인증">
        <FormAlert>{errorText(verify.error)}</FormAlert>
        <ResendVerificationForm initialEmail={initialEmail} />
      </AuthCard>
    )
  }
  if (verify.isSuccess) {
    return (
      <AuthCard title="이메일 인증">
        <FormStatus>이메일이 인증됐어요. 이제 로그인할 수 있어요.</FormStatus>
        <Link to="/login" className="button button--primary">
          로그인하러 가기
        </Link>
      </AuthCard>
    )
  }
  return (
    <AuthCard title="이메일 인증">
      <p role="status">인증하는 중…</p>
    </AuthCard>
  )
}
