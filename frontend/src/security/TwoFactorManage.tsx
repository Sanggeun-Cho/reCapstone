import { useMutation } from '@tanstack/react-query'
import { useState, type FormEvent } from 'react'
import { api } from '../api/client'
import type { components } from '../api/schema'
import { Field } from '../components/Field'
import { FormAlert } from '../components/Notices'
import { RecoveryCodes } from '../components/RecoveryCodes'
import { errorText } from '../lib/formErrors'

type CodesRes = components['schemas']['TwoFactorRecoveryCodesRes']

interface Props {
  /** 운영자는 2단계 인증을 끌 수 없다(정책 10.2) */
  canDisable?: boolean
  /** 2단계 인증을 껐을 때 */
  onChanged: () => void
}

/** 2단계 인증이 켜진 상태: 끄기(비밀번호 + 코드)와 복구 코드 다시 만들기. */
export function TwoFactorManage({ canDisable = true, onChanged }: Props) {
  return (
    <div className="form">
      <p>2단계 인증이 켜져 있어요.</p>
      <RecoveryRegenerate />
      {canDisable && <DisableTwoFactor onDisabled={onChanged} />}
    </div>
  )
}

function RecoveryRegenerate() {
  const [code, setCode] = useState('')
  const regenerate = useMutation({
    mutationFn: (value: string) => api.post<CodesRes>('/users/me/2fa/recovery-codes', { code: value }),
    onSettled: () => setCode(''),
  })

  function submit(event: FormEvent) {
    event.preventDefault()
    regenerate.mutate(code.trim())
  }

  return (
    <form className="me-section" onSubmit={submit} noValidate>
      <fieldset>
        <legend>복구 코드 다시 만들기</legend>
        <p>새 복구 코드를 만들면 이전 복구 코드는 쓸 수 없어요.</p>
        {regenerate.isError && <FormAlert>{errorText(regenerate.error)}</FormAlert>}
        {regenerate.isSuccess && (
          <>
            <RecoveryCodes codes={regenerate.data.recoveryCodes ?? []} />
            <div className="form__actions">
              <button type="button" className="button button--primary" onClick={() => regenerate.reset()}>
                저장했어요
              </button>
            </div>
          </>
        )}
        <Field label="인증 코드" autoComplete="one-time-code" value={code} onChange={(event) => setCode(event.target.value)} />
        <div className="form__actions">
          <button type="submit" className="button button--secondary" disabled={regenerate.isPending}>
            복구 코드 다시 만들기
          </button>
        </div>
      </fieldset>
    </form>
  )
}

function DisableTwoFactor({ onDisabled }: { onDisabled: () => void }) {
  const [password, setPassword] = useState('')
  const [code, setCode] = useState('')
  const disable = useMutation({
    mutationFn: () => api.post('/users/me/2fa/disable', { password, code: code.trim() }),
    onSuccess: onDisabled,
    onSettled: () => {
      setPassword('')
      setCode('')
    },
  })

  function submit(event: FormEvent) {
    event.preventDefault()
    disable.mutate()
  }

  return (
    <form className="me-section" onSubmit={submit} noValidate>
      <fieldset>
        <legend>2단계 인증 끄기</legend>
        <p>끄면 로그인할 때 비밀번호만 확인해요. 본인 확인을 위해 비밀번호와 인증 코드를 모두 입력하세요.</p>
        {disable.isError && <FormAlert>{errorText(disable.error)}</FormAlert>}
        <Field label="비밀번호" type="password" autoComplete="current-password" value={password} onChange={(event) => setPassword(event.target.value)} />
        <Field label="인증 코드" autoComplete="one-time-code" value={code} onChange={(event) => setCode(event.target.value)} />
        <div className="form__actions">
          <button type="submit" className="button button--danger" disabled={disable.isPending}>
            2단계 인증 끄기
          </button>
        </div>
      </fieldset>
    </form>
  )
}
