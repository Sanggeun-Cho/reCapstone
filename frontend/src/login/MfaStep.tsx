import { useMutation } from '@tanstack/react-query'
import { useState, type FormEvent } from 'react'
import { ApiError, api } from '../api/client'
import type { components } from '../api/schema'
import { Field } from '../components/Field'
import { FormAlert } from '../components/Notices'
import { errorText } from '../lib/formErrors'

export type LoginResult = components['schemas']['AuthLoginRes']

interface Props {
  onVerified: (result: LoginResult) => void
  /** 코드를 입력하는 사이 로그인 세션이 만료됨 → 로그인부터 다시 */
  onExpired: () => void
}

/** 로그인 2단계: 인증 앱 코드나 복구 코드를 입력한다(정책 7.2, 7.3). */
export function MfaStep({ onVerified, onExpired }: Props) {
  const [code, setCode] = useState('')
  const verify = useMutation({
    mutationFn: (value: string) => api.post<LoginResult>('/auth/login/mfa', { code: value }),
    onSuccess: (result) => onVerified(result),
    onError: (error) => {
      setCode('')
      if (error instanceof ApiError && error.code === 'MFA_SESSION_EXPIRED') onExpired()
    },
  })

  function submit(event: FormEvent) {
    event.preventDefault()
    verify.mutate(code.trim())
  }

  const showError = verify.isError && !(verify.error instanceof ApiError && verify.error.code === 'MFA_SESSION_EXPIRED')
  return (
    <form className="form" onSubmit={submit} noValidate>
      <p>인증 앱에 표시된 6자리 코드를 입력하세요. 앱을 쓸 수 없으면 복구 코드를 입력할 수 있어요.</p>
      {showError && <FormAlert>{errorText(verify.error)}</FormAlert>}
      <Field
        label="인증 코드"
        inputMode="text"
        autoComplete="one-time-code"
        autoFocus
        value={code}
        onChange={(event) => setCode(event.target.value)}
      />
      <button type="submit" className="button button--primary" disabled={verify.isPending}>
        확인
      </button>
    </form>
  )
}
