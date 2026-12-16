import { useMutation, useQueryClient } from '@tanstack/react-query'
import { useState, type FormEvent } from 'react'
import { ApiError, api } from '../api/client'
import { messageOf } from '../api/errorMessages'
import { Field } from '../components/Field'
import { FormAlert, FormStatus } from '../components/Notices'
import { sessionsKey } from './sessionsKey'
import { errorText, fieldErrorsOf, needsAlert } from '../lib/formErrors'

/** 비밀번호 변경. 성공하면 현재 기기를 뺀 다른 기기는 서버가 로그아웃시킨다(정책 7.6). */
export function PasswordChange() {
  const queryClient = useQueryClient()
  const [current, setCurrent] = useState('')
  const [next, setNext] = useState('')
  const change = useMutation({
    mutationFn: () => api.put('/users/me/password', { currentPassword: current, newPassword: next }),
    onSuccess: () => {
      setCurrent('')
      setNext('')
      void queryClient.invalidateQueries({ queryKey: sessionsKey })
    },
  })

  function submit(event: FormEvent) {
    event.preventDefault()
    change.mutate()
  }

  const error = change.error
  const fields = fieldErrorsOf(error)
  const mismatch = error instanceof ApiError && error.code === 'CURRENT_PASSWORD_MISMATCH'
  if (mismatch) fields.currentPassword = messageOf(error)
  return (
    <form className="form" onSubmit={submit} noValidate>
      {needsAlert(error, ['currentPassword', 'newPassword']) && !mismatch && <FormAlert>{errorText(error)}</FormAlert>}
      <Field
        label="현재 비밀번호"
        type="password"
        autoComplete="current-password"
        value={current}
        onChange={(event) => setCurrent(event.target.value)}
        error={fields.currentPassword}
      />
      <Field
        label="새 비밀번호"
        type="password"
        autoComplete="new-password"
        hint="8자 이상 64자 이하"
        value={next}
        onChange={(event) => setNext(event.target.value)}
        error={fields.newPassword}
      />
      <div className="form__actions">
        <button type="submit" className="button button--primary" disabled={change.isPending}>
          비밀번호 바꾸기
        </button>
      </div>
      {change.isSuccess && <FormStatus>비밀번호를 바꿨어요</FormStatus>}
    </form>
  )
}
