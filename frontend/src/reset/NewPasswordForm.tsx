import { useMutation } from '@tanstack/react-query'
import { useState, type FormEvent, type ReactNode } from 'react'
import { useNavigate, useSearchParams } from 'react-router'
import { ApiError, api } from '../api/client'
import { getErrorMessage } from '../api/errorMessages'
import { AuthCard } from '../components/AuthCard'
import { Field } from '../components/Field'
import { FormAlert } from '../components/Notices'
import { errorText, fieldErrorsOf, hasNoFieldErrors } from '../lib/formErrors'

interface Props {
  title: string
  endpoint: string
  submitLabel: string
  /** 성공한 뒤 로그인 화면에 보일 안내 */
  doneNotice: string
  /** token이 무효일 때 오류 옆에 둘 다음 행동(예: 메일 다시 받기 링크) */
  invalidTokenAction?: ReactNode
}

/** 메일 링크(?token=)로 새 비밀번호를 정하는 공용 폼. 비밀번호 재설정과 운영자 최초 설정이 함께 쓴다. */
export function NewPasswordForm({ title, endpoint, submitLabel, doneNotice, invalidTokenAction }: Props) {
  const [params] = useSearchParams()
  const token = params.get('token')
  const navigate = useNavigate()
  const [password, setPassword] = useState('')
  const [confirm, setConfirm] = useState('')
  const [mismatch, setMismatch] = useState(false)
  const submitNew = useMutation({
    mutationFn: (newPassword: string) => api.post(endpoint, { token, newPassword }),
    onSuccess: () => void navigate('/login', { replace: true, state: { notice: doneNotice } }),
  })

  function submit(event: FormEvent) {
    event.preventDefault()
    if (password !== confirm) {
      setMismatch(true)
      return
    }
    setMismatch(false)
    submitNew.mutate(password)
  }

  const error = submitNew.error
  const invalidToken = !token || (error instanceof ApiError && error.code === 'INVALID_TOKEN')
  if (invalidToken) {
    return (
      <AuthCard title={title}>
        <FormAlert>{getErrorMessage('INVALID_TOKEN')}</FormAlert>
        {invalidTokenAction}
      </AuthCard>
    )
  }
  const fields = fieldErrorsOf(error)
  return (
    <AuthCard title={title}>
      <form className="form" onSubmit={submit} noValidate>
        {error && hasNoFieldErrors(error) && <FormAlert>{errorText(error)}</FormAlert>}
        <Field
          label="새 비밀번호"
          type="password"
          autoComplete="new-password"
          hint="8자 이상 64자 이하"
          value={password}
          onChange={(event) => setPassword(event.target.value)}
          error={fields.newPassword}
        />
        <Field
          label="새 비밀번호 확인"
          type="password"
          autoComplete="new-password"
          value={confirm}
          onChange={(event) => setConfirm(event.target.value)}
          error={mismatch ? '비밀번호가 서로 달라요.' : undefined}
        />
        <button type="submit" className="button button--primary" disabled={submitNew.isPending}>
          {submitLabel}
        </button>
      </form>
    </AuthCard>
  )
}
