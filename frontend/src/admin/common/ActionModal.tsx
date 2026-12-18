import { useEffect, useId, useRef, useState, type FormEvent } from 'react'
import { Field } from '../../components/Field'
import { FormAlert } from '../../components/Notices'
import { errorText } from '../../lib/formErrors'

export interface ActionInput {
  reason: string
  reauth: { code: string }
}

interface Props {
  title: string
  confirmLabel: string
  /** 서버 호출. 실패하면 던지면 되고, 오류 문구는 창 안에 보인다 */
  onSubmit: (input: ActionInput) => Promise<void>
  onClose: () => void
}

/** 운영 변경 작업 공용 모달: 사유(필수)와 본인 재확인 코드(필수)를 받는다(정책 10.2 제5항, 10.7 제1항). */
export function ActionModal({ title, confirmLabel, onSubmit, onClose }: Props) {
  const titleId = useId()
  const body = useRef<HTMLFormElement>(null)
  const [reason, setReason] = useState('')
  const [code, setCode] = useState('')
  const [fieldErrors, setFieldErrors] = useState<{ reason?: string; code?: string }>({})
  const [error, setError] = useState<unknown>(null)
  const [pending, setPending] = useState(false)

  useEffect(() => {
    // 창을 연 버튼으로 포커스를 돌려주기 위해 열릴 때의 포커스를 기억한다
    const opener = document.activeElement instanceof HTMLElement ? document.activeElement : null
    body.current?.querySelector('input')?.focus()
    return () => opener?.focus()
  }, [])
  useEffect(() => {
    const onKeyDown = (event: KeyboardEvent) => {
      if (event.key === 'Escape' && !pending) onClose()
    }
    document.addEventListener('keydown', onKeyDown)
    return () => document.removeEventListener('keydown', onKeyDown)
  }, [onClose, pending])

  async function submit(event: FormEvent) {
    event.preventDefault()
    if (pending) return
    const trimmedReason = reason.trim()
    const trimmedCode = code.trim()
    const errors: { reason?: string; code?: string } = {}
    if (!trimmedReason) errors.reason = '사유를 입력해 주세요.'
    if (!trimmedCode) errors.code = '인증 코드를 입력해 주세요.'
    setFieldErrors(errors)
    if (errors.reason || errors.code) return
    setPending(true)
    setError(null)
    try {
      await onSubmit({ reason: trimmedReason, reauth: { code: trimmedCode } })
    } catch (caught) {
      setError(caught)
      // 일회용 코드는 다시 쓸 수 없으니 비운다. 사유는 남겨 다시 쓰지 않게 한다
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
        <form ref={body} className="form" onSubmit={(event) => void submit(event)} noValidate>
          {error != null && <FormAlert>{errorText(error)}</FormAlert>}
          <Field label="사유" maxLength={500} value={reason} onChange={(event) => setReason(event.target.value)} error={fieldErrors.reason} />
          <Field
            label="인증 코드"
            autoComplete="one-time-code"
            value={code}
            onChange={(event) => setCode(event.target.value)}
            error={fieldErrors.code}
          />
          <p className="field__hint">이 작업은 운영 기록에 남습니다.</p>
          <div className="form__actions">
            <button type="submit" className="button button--primary" disabled={pending}>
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
