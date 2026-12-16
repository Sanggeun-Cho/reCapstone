import { useEffect, useId, useRef, useState, type FormEvent } from 'react'
import { errorText } from '../lib/formErrors'
import { Field } from './Field'
import { FormAlert } from './Notices'

export interface Reauth {
  password?: string
  code?: string
}

interface Props {
  title?: string
  description: string
  confirmLabel: string
  /** 2단계 인증을 켠 사용자는 인증 코드로도 확인할 수 있다 */
  withCode?: boolean
  /** 서버 호출. 실패하면 던지면 되고, 오류 문구는 창 안에 보인다 */
  onSubmit: (reauth: Reauth) => Promise<void>
  onClose: () => void
}

/** 본인 재확인 공용 창. 비밀번호 또는 인증 코드를 입력받아 onSubmit에 넘긴다(REAUTH_FAILED는 창 안에 보인다). */
export function ReauthModal({ title = '본인 확인', description, confirmLabel, withCode = false, onSubmit, onClose }: Props) {
  const titleId = useId()
  const firstInput = useRef<HTMLDivElement>(null)
  const [password, setPassword] = useState('')
  const [code, setCode] = useState('')
  const [error, setError] = useState<unknown>(null)
  const [pending, setPending] = useState(false)

  useEffect(() => {
    firstInput.current?.querySelector('input')?.focus()
    const onKeyDown = (event: KeyboardEvent) => {
      if (event.key === 'Escape') onClose()
    }
    document.addEventListener('keydown', onKeyDown)
    return () => document.removeEventListener('keydown', onKeyDown)
  }, [onClose])

  async function submit(event: FormEvent) {
    event.preventDefault()
    setPending(true)
    setError(null)
    const reauth: Reauth = {}
    if (password) reauth.password = password
    if (code.trim()) reauth.code = code.trim()
    try {
      await onSubmit(reauth)
    } catch (caught) {
      setError(caught)
      setPassword('')
      setCode('')
    } finally {
      setPending(false)
    }
  }

  return (
    <div className="modal-backdrop">
      <div className="sheet modal" role="dialog" aria-modal="true" aria-labelledby={titleId}>
        <h2 id={titleId} className="sheet__title">
          {title}
        </h2>
        <p>{description}</p>
        <form className="form" onSubmit={(event) => void submit(event)} noValidate>
          {error != null && <FormAlert>{errorText(error)}</FormAlert>}
          <div ref={firstInput} className="form">
            <Field
              label="비밀번호"
              type="password"
              autoComplete="current-password"
              value={password}
              onChange={(event) => setPassword(event.target.value)}
            />
            {withCode && (
              <Field
                label="인증 코드"
                autoComplete="one-time-code"
                hint="비밀번호 대신 인증 앱의 코드나 복구 코드로 확인할 수 있어요."
                value={code}
                onChange={(event) => setCode(event.target.value)}
              />
            )}
          </div>
          <div className="form__actions">
            <button type="submit" className="button button--danger" disabled={pending}>
              {confirmLabel}
            </button>
            <button type="button" className="button button--quiet" onClick={onClose}>
              취소
            </button>
          </div>
        </form>
      </div>
    </div>
  )
}
