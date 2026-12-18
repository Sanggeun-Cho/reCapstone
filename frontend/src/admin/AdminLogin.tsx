import { useMutation, useQueryClient } from '@tanstack/react-query'
import { useEffect, useState, type FormEvent } from 'react'
import { Link, useLocation, useNavigate } from 'react-router'
import { ApiError, api } from '../api/client'
import { getErrorMessage } from '../api/errorMessages'
import { meQueryKey } from '../app/auth'
import { AuthCard } from '../components/AuthCard'
import { Field } from '../components/Field'
import { FormAlert, FormStatus } from '../components/Notices'
import { errorText } from '../lib/formErrors'
import { MfaStep, type LoginResult } from '../login/MfaStep'

/** 운영자 로그인. 일반 로그인 API를 쓰고, 2단계 인증 코드가 필수다(정책 10.2). */
export function AdminLogin() {
  const navigate = useNavigate()
  const location = useLocation()
  const queryClient = useQueryClient()
  // 로그인 화면이 열렸다는 것은 로그인 상태가 아니라는 뜻이다. 이전 사용자의 서버 데이터를 남기지 않는다
  useEffect(() => {
    queryClient.clear()
  }, [queryClient])
  const [step, setStep] = useState<'credentials' | 'mfa'>('credentials')
  const [email, setEmail] = useState('')
  const [password, setPassword] = useState('')
  const [expired, setExpired] = useState(false)
  const [setupRequired, setSetupRequired] = useState(false)

  function finish(result: LoginResult) {
    queryClient.removeQueries({ queryKey: meQueryKey })
    if (result.twoFactorSetupRequired) {
      setSetupRequired(true)
      setStep('credentials')
    } else {
      void navigate('/admin', { replace: true })
    }
  }

  const login = useMutation({
    mutationFn: () => api.post<LoginResult>('/auth/login', { email: email.trim(), password }),
    onSuccess: (result) => {
      setPassword('')
      if (result.mfaRequired) setStep('mfa')
      else finish(result)
    },
    onError: () => setPassword(''),
  })

  function submit(event: FormEvent) {
    event.preventDefault()
    setExpired(false)
    setSetupRequired(false)
    login.mutate()
  }

  if (step === 'mfa') {
    return (
      <AuthCard title="2단계 인증">
        <MfaStep
          onVerified={finish}
          onExpired={() => {
            setExpired(true)
            login.reset()
            setStep('credentials')
          }}
        />
      </AuthCard>
    )
  }

  const notice = (location.state as { notice?: unknown } | null)?.notice
  const error = login.error
  return (
    <AuthCard title="운영자 로그인">
      {typeof notice === 'string' && <FormStatus>{notice}</FormStatus>}
      <form className="form" onSubmit={submit} noValidate>
        {setupRequired && (
          <FormAlert>
            {getErrorMessage('OPERATOR_TWO_FACTOR_REQUIRED')} <Link to="/me/security">2단계 인증 등록</Link>
          </FormAlert>
        )}
        {(error || expired) && <FormAlert>{expired ? getErrorMessage('MFA_SESSION_EXPIRED') : errorText(error)}</FormAlert>}
        <Field label="이메일" type="email" autoComplete="email" value={email} onChange={(event) => setEmail(event.target.value)} />
        <Field
          label="비밀번호"
          type="password"
          autoComplete="current-password"
          value={password}
          onChange={(event) => setPassword(event.target.value)}
        />
        <button type="submit" className="button button--primary" disabled={login.isPending || (error instanceof ApiError && error.status === 423)}>
          로그인
        </button>
      </form>
    </AuthCard>
  )
}
