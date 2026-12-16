import { useMutation } from '@tanstack/react-query'
import { useState, type FormEvent } from 'react'
import { api } from '../api/client'
import { Field } from '../components/Field'
import { FormAlert, FormStatus } from '../components/Notices'
import { errorText, fieldErrorsOf, hasNoFieldErrors } from '../lib/formErrors'

/** 인증 메일 다시 받기. 가입 여부가 드러나지 않도록 서버는 항상 202로 답한다(정책 7.1). */
export function ResendVerificationForm({ initialEmail = '' }: { initialEmail?: string }) {
  const [email, setEmail] = useState(initialEmail)
  const resend = useMutation({
    mutationFn: (value: string) => api.post('/auth/email-verification/resend', { email: value }),
  })

  function submit(event: FormEvent) {
    event.preventDefault()
    resend.mutate(email.trim())
  }

  if (resend.isSuccess) return <FormStatus>메일을 보냈어요. 가입한 이메일이라면 곧 도착해요.</FormStatus>
  const fields = fieldErrorsOf(resend.error)
  return (
    <form className="form" onSubmit={submit} noValidate>
      {resend.error && hasNoFieldErrors(resend.error) && <FormAlert>{errorText(resend.error)}</FormAlert>}
      <Field label="이메일" type="email" autoComplete="email" value={email} onChange={(event) => setEmail(event.target.value)} error={fields.email} />
      <button type="submit" className="button button--primary" disabled={resend.isPending}>
        인증 메일 다시 받기
      </button>
    </form>
  )
}
