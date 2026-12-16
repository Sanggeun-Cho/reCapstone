import { useMutation } from '@tanstack/react-query'
import { useState, type FormEvent } from 'react'
import { Link } from 'react-router'
import { api } from '../api/client'
import { AuthCard } from '../components/AuthCard'
import { Field } from '../components/Field'
import { FormAlert, FormStatus } from '../components/Notices'
import { errorText, fieldErrorsOf, hasNoFieldErrors } from '../lib/formErrors'

/** 비밀번호 재설정 메일 요청. 가입 여부가 드러나지 않도록 서버는 항상 202로 답한다(정책 7.6). */
export function PasswordResetPage() {
  const [email, setEmail] = useState('')
  const request = useMutation({
    mutationFn: () => api.post('/auth/password-reset', { email: email.trim() }),
  })

  function submit(event: FormEvent) {
    event.preventDefault()
    request.mutate()
  }

  const fields = fieldErrorsOf(request.error)
  return (
    <AuthCard title="비밀번호 재설정">
      {request.isSuccess ? (
        <FormStatus>가입된 이메일이라면 재설정 메일을 보냈어요. 메일함을 확인해 주세요.</FormStatus>
      ) : (
        <form className="form" onSubmit={submit} noValidate>
          <p>가입한 이메일을 입력하면 비밀번호를 다시 정할 수 있는 링크를 보내 드려요.</p>
          {request.error && hasNoFieldErrors(request.error) && <FormAlert>{errorText(request.error)}</FormAlert>}
          <Field label="이메일" type="email" autoComplete="email" value={email} onChange={(event) => setEmail(event.target.value)} error={fields.email} />
          <button type="submit" className="button button--primary" disabled={request.isPending}>
            재설정 메일 받기
          </button>
        </form>
      )}
      <p className="auth-card__links">
        <Link to="/login">로그인으로</Link>
      </p>
    </AuthCard>
  )
}
