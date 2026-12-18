import { useMutation } from '@tanstack/react-query'
import { useEffect, useState, type FormEvent, type ReactNode } from 'react'
import { useLocation, useNavigate, useSearchParams } from 'react-router'
import { ApiError, api } from '../api/client'
import { getErrorMessage } from '../api/errorMessages'
import { AuthCard } from '../components/AuthCard'
import { Field } from '../components/Field'
import { FormAlert } from '../components/Notices'
import { errorText, fieldErrorsOf, needsAlert } from '../lib/formErrors'

interface Props {
  title: string
  endpoint: string
  submitLabel: string
  /** 성공한 뒤 로그인 화면에 보일 안내 */
  doneNotice: string
  /** token이 무효일 때 오류 옆에 둘 다음 행동(예: 메일 다시 받기 링크) */
  invalidTokenAction?: ReactNode
  /** 성공한 뒤 이동할 로그인 화면 경로. 기본은 일반 로그인 */
  loginPath?: string
}

/** 메일 링크(?token=)로 새 비밀번호를 정하는 공용 폼. 비밀번호 재설정과 운영자 최초 설정이 함께 쓴다. */
export function NewPasswordForm({ title, endpoint, submitLabel, doneNotice, invalidTokenAction, loginPath = '/login' }: Props) {
  const [params] = useSearchParams()
  const navigate = useNavigate()
  const { pathname } = useLocation()
  // token은 처음 한 번만 읽고 주소창에서는 지운다(방문 기록·화면 공유에 일회용 token이 남지 않게). 공백뿐이면 없는 것으로 본다
  const [token] = useState(() => params.get('token')?.trim() || null)
  useEffect(() => {
    if (params.has('token')) void navigate({ pathname }, { replace: true })
  }, [params, navigate, pathname])
  const [password, setPassword] = useState('')
  const [confirm, setConfirm] = useState('')
  const [mismatch, setMismatch] = useState(false)
  const submitNew = useMutation({
    mutationFn: (newPassword: string) => api.post(endpoint, { token, newPassword }),
    onSuccess: () => void navigate(loginPath, { replace: true, state: { notice: doneNotice } }),
    onError: () => {
      setPassword('')
      setConfirm('')
    },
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
        {needsAlert(error, ['newPassword']) && <FormAlert>{errorText(error)}</FormAlert>}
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
