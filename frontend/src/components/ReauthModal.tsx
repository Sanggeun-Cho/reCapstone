import { useEffect, useId, useRef, useState, type FormEvent, type ReactNode } from 'react'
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
  /** 2단계 인증을 켠 사용자는 인증 코드(또는 복구 코드)로만, 켜지 않은 사용자는 비밀번호로만 확인한다(정책 7.5 제2항) */
  withCode?: boolean
  /** 재확인 입력 앞에 둘 추가 입력(예: 그룹 삭제의 이름 확인). 창이 열릴 때 첫 입력으로 포커스가 간다 */
  children?: ReactNode
  /** false이면 제출 버튼을 막는다(추가 입력이 아직 맞지 않을 때). 기본 true */
  canSubmit?: boolean
  /** 서버 호출. 실패하면 던지면 되고, 오류 문구는 창 안에 보인다 */
  onSubmit: (reauth: Reauth) => Promise<void>
  onClose: () => void
}

/** 본인 재확인 공용 창(정책 7.5). 2단계 인증을 켠 사용자는 코드, 아니면 비밀번호를 입력받아 onSubmit에 넘긴다(REAUTH_FAILED는 창 안에 보인다). */
export function ReauthModal({ title = '본인 확인', description, confirmLabel, withCode = false, children, canSubmit = true, onSubmit, onClose }: Props) {
  const titleId = useId()
  const descriptionId = useId()
  const firstInput = useRef<HTMLDivElement>(null)
  const [password, setPassword] = useState('')
  const [code, setCode] = useState('')
  const [error, setError] = useState<unknown>(null)
  const [pending, setPending] = useState(false)

  useEffect(() => {
    // 창을 연 버튼으로 포커스를 돌려주기 위해 열릴 때의 포커스를 기억한다
    const opener = document.activeElement instanceof HTMLElement ? document.activeElement : null
    firstInput.current?.querySelector('input')?.focus()
    return () => opener?.focus()
  }, [])
  useEffect(() => {
    const onKeyDown = (event: KeyboardEvent) => {
      // 요청을 보내는 중에는 닫지 않는다(결과와 오류를 놓치지 않게)
      if (event.key === 'Escape' && !pending) onClose()
    }
    document.addEventListener('keydown', onKeyDown)
    return () => document.removeEventListener('keydown', onKeyDown)
  }, [onClose, pending])

  async function submit(event: FormEvent) {
    event.preventDefault()
    if (pending || !canSubmit) return
    setPending(true)
    setError(null)
    const reauth: Reauth = {}
    if (withCode) reauth.code = code.trim()
    else reauth.password = password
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
      <div className="sheet modal" role="dialog" aria-modal="true" aria-labelledby={titleId} aria-describedby={descriptionId}>
        <h2 id={titleId} className="sheet__title">
          {title}
        </h2>
        <p id={descriptionId}>{description}</p>
        <form className="form" onSubmit={(event) => void submit(event)} noValidate>
          {error != null && <FormAlert>{errorText(error)}</FormAlert>}
          <div ref={firstInput} className="form">
            {children}
            {withCode ? (
              <Field
                label="인증 코드"
                autoComplete="one-time-code"
                hint="인증 앱의 코드나 복구 코드를 입력하세요."
                value={code}
                onChange={(event) => setCode(event.target.value)}
              />
            ) : (
              <Field
                label="비밀번호"
                type="password"
                autoComplete="current-password"
                value={password}
                onChange={(event) => setPassword(event.target.value)}
              />
            )}
          </div>
          <div className="form__actions">
            <button type="submit" className="button button--danger" disabled={pending || !canSubmit}>
              {confirmLabel}
            </button>
            <button type="button" className="button button--quiet" disabled={pending} onClick={onClose}>
              취소
            </button>
          </div>
        </form>
      </div>
    </div>
  )
}
