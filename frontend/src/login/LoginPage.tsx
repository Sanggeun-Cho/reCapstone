import { useMutation, useQueryClient } from '@tanstack/react-query'
import { useEffect, useState, type FormEvent } from 'react'
import { Link, useLocation, useNavigate } from 'react-router'
import { ApiError, api } from '../api/client'
import { getErrorMessage } from '../api/errorMessages'
import { meQueryKey } from '../app/auth'
import { AuthCard } from '../components/AuthCard'
import { Field } from '../components/Field'
import { FormAlert, FormStatus } from '../components/Notices'
import { errorText, unlockAtOf } from '../lib/formErrors'
import { MfaStep, type LoginResult } from './MfaStep'

/** 로그인 뒤 돌아갈 경로. 같은 사이트 안의 경로만 받는다(//로 시작하는 외부 주소 차단). */
function safeFrom(state: unknown): string | undefined {
  const from = (state as { from?: unknown } | null)?.from
  // 같은 사이트 안의 경로만: /로 시작하고 //·\\·제어 문자가 없어야 한다
  if (typeof from !== 'string' || !from.startsWith('/') || from.startsWith('//') || from.includes('\\')) return undefined
  return [...from].some((char) => char.charCodeAt(0) < 32) ? undefined : from
}

function noticeOf(state: unknown): string | undefined {
  const notice = (state as { notice?: unknown } | null)?.notice
  return typeof notice === 'string' ? notice : undefined
}

/** 로그인. 2단계 인증을 켰으면 코드 입력 단계로 이어진다(정책 7.2). */
export function LoginPage() {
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
  const [expiredMessage, setExpiredMessage] = useState<string | null>(null)
  const [lockedUntil, setLockedUntil] = useState<number | null>(null)

  function finish(result: LoginResult) {
    // 이전의 "로그인 안 됨" 응답이 남아 있지 않게 비운다
    queryClient.removeQueries({ queryKey: meQueryKey })
    if (result.twoFactorSetupRequired) {
      void navigate('/me/security', { replace: true })
    } else if (result.user?.role === 'OPERATOR') {
      void navigate('/admin', { replace: true })
    } else {
      void navigate(safeFrom(location.state) ?? '/', { replace: true })
    }
  }

  const login = useMutation({
    mutationFn: () => api.post<LoginResult>('/auth/login', { email: email.trim(), password }),
    onSuccess: (result) => {
      if (result.mfaRequired) {
        // 비밀번호 확인이 끝났으니 화면 상태에서 지운다
        setPassword('')
        setStep('mfa')
      }
      else finish(result)
    },
    onError: (error) => {
      setPassword('')
      const unlockAt = unlockAtOf(error)
      if (error instanceof ApiError && error.status === 423 && unlockAt) setLockedUntil(new Date(unlockAt).getTime())
    },
  })

  // 잠금 해제 시각이 지나면 제출 버튼을 다시 연다
  useEffect(() => {
    if (lockedUntil === null) return
    const wait = Math.max(lockedUntil - Date.now(), 0)
    const timer = window.setTimeout(() => setLockedUntil(null), Math.min(wait, 2 ** 31 - 1))
    return () => window.clearTimeout(timer)
  }, [lockedUntil])

  function submit(event: FormEvent) {
    event.preventDefault()
    setExpiredMessage(null)
    login.mutate()
  }

  if (step === 'mfa') {
    return (
      <AuthCard title="2단계 인증">
        <MfaStep
          onVerified={finish}
          onExpired={() => {
            setExpiredMessage(getErrorMessage('MFA_SESSION_EXPIRED'))
            login.reset()
            setStep('credentials')
          }}
        />
      </AuthCard>
    )
  }

  const error = login.error
  const notVerified = error instanceof ApiError && error.code === 'EMAIL_NOT_VERIFIED'
  const notice = noticeOf(location.state)
  return (
    <AuthCard title="로그인">
      {notice && <FormStatus>{notice}</FormStatus>}
      <form className="form" onSubmit={submit} noValidate>
        {(error || expiredMessage) && (
          <FormAlert>
            {error ? errorText(error) : expiredMessage}
            {notVerified && (
              <>
                {' '}
                <Link to="/verify-email" state={{ email: email.trim() }}>
                  인증 메일 다시 받기
                </Link>
              </>
            )}
          </FormAlert>
        )}
        <Field
          label="이메일"
          type="email"
          autoComplete="email"
          value={email}
          onChange={(event) => {
            setEmail(event.target.value)
            // 잠금은 계정 단위라 다른 이메일로 바꾸면 버튼을 다시 연다
            setLockedUntil(null)
          }}
        />
        <Field
          label="비밀번호"
          type="password"
          autoComplete="current-password"
          value={password}
          onChange={(event) => setPassword(event.target.value)}
        />
        <button type="submit" className="button button--primary" disabled={login.isPending || lockedUntil !== null}>
          로그인
        </button>
      </form>
      <p className="auth-card__links">
        <Link to="/signup">가입하기</Link>
        <Link to="/password-reset">비밀번호를 잊었어요</Link>
      </p>
    </AuthCard>
  )
}
