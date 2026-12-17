import { useMutation } from '@tanstack/react-query'
import { useState, type FormEvent } from 'react'
import { Link } from 'react-router'
import { ApiError, api } from '../api/client'
import { messageOf } from '../api/errorMessages'
import type { components } from '../api/schema'
import { AuthCard } from '../components/AuthCard'
import { Field } from '../components/Field'
import { FormAlert, FormStatus } from '../components/Notices'
import { fieldErrorsOf, needsAlert } from '../lib/formErrors'

const SHOWN = ['name', 'email', 'password', 'workPhone']
type SignupReq = components['schemas']['UserSignupReq']

/** 가입. 성공하면 인증 메일 안내로 바뀐다(이메일 인증을 마쳐야 로그인할 수 있다, 정책 7.1). */
export function SignupPage() {
  const [form, setForm] = useState({ name: '', email: '', password: '', workPhone: '' })
  const signup = useMutation({
    mutationFn: (body: SignupReq) => api.post('/users', body),
    // 가입이 끝나면 비밀번호를 화면 상태에 남기지 않는다
    onSuccess: () => setForm((prev) => ({ ...prev, password: '' })),
  })

  function submit(event: FormEvent) {
    event.preventDefault()
    const body: SignupReq = { email: form.email.trim(), name: form.name.trim(), password: form.password }
    if (form.workPhone.trim()) body.workPhone = form.workPhone.trim()
    signup.mutate(body)
  }

  const set = (key: keyof typeof form) => (event: { target: { value: string } }) =>
    setForm((prev) => ({ ...prev, [key]: event.target.value }))

  if (signup.isSuccess) {
    return (
      <AuthCard title="가입을 시작했어요">
        <FormStatus>{form.email.trim()}로 인증 메일을 보냈어요. 메일의 링크를 열면 가입이 끝나요.</FormStatus>
        <p className="auth-card__links">
          <Link to="/verify-email" state={{ email: form.email.trim() }}>
            인증 메일 다시 받기
          </Link>
          <Link to="/login">로그인으로</Link>
        </p>
      </AuthCard>
    )
  }

  const error = signup.error
  const fields = fieldErrorsOf(error)
  const code = error instanceof ApiError ? error.code : undefined
  if (code === 'EMAIL_DUPLICATED') fields.email = messageOf(error)
  const pending = code === 'EMAIL_PENDING_VERIFICATION'

  return (
    <AuthCard title="가입하기">
      <form className="form" onSubmit={submit} noValidate>
        {needsAlert(error, SHOWN) && code !== 'EMAIL_DUPLICATED' && (
          <FormAlert>
            {messageOf(error)}
            {pending && (
              <>
                {' '}
                <Link to="/verify-email" state={{ email: form.email.trim() }}>
                  인증 메일 다시 받기
                </Link>
              </>
            )}
          </FormAlert>
        )}
        <Field label="이름" autoComplete="name" value={form.name} onChange={set('name')} error={fields.name} />
        <Field label="이메일" type="email" autoComplete="email" value={form.email} onChange={set('email')} error={fields.email} />
        <Field
          label="비밀번호"
          type="password"
          autoComplete="new-password"
          hint="8자 이상 64자 이하"
          value={form.password}
          onChange={set('password')}
          error={fields.password}
        />
        <Field
          label="업무 전화번호"
          type="tel"
          autoComplete="tel"
          hint="선택 사항이에요."
          value={form.workPhone}
          onChange={set('workPhone')}
          error={fields.workPhone}
        />
        <button type="submit" className="button button--primary" disabled={signup.isPending}>
          가입하기
        </button>
      </form>
      <p className="auth-card__links">
        이미 계정이 있나요? <Link to="/login">로그인</Link>
      </p>
    </AuthCard>
  )
}
