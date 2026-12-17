import { useState } from 'react'
import { errorText } from '../lib/formErrors'
import { Modal } from './Modal'
import { FormAlert } from './Notices'

interface Props {
  title: string
  description: string
  confirmLabel: string
  /** 서버 호출. 실패하면 던지면 되고, 오류 문구는 창 안에 보인다. 성공하면 호출한 쪽이 창을 닫는다 */
  onConfirm: () => Promise<void>
  onClose: () => void
}

/** 되돌리기 어려운 동작 앞의 확인 창(제거, 떠나기 등). 재확인 입력이 필요하면 ReauthModal을 쓴다. */
export function ConfirmModal({ title, description, confirmLabel, onConfirm, onClose }: Props) {
  const [error, setError] = useState<unknown>(null)
  const [pending, setPending] = useState(false)

  async function confirm() {
    setPending(true)
    setError(null)
    try {
      await onConfirm()
    } catch (caught) {
      setError(caught)
    } finally {
      setPending(false)
    }
  }

  return (
    <Modal title={title} busy={pending} onClose={onClose}>
      <p>{description}</p>
      {error != null && <FormAlert>{errorText(error)}</FormAlert>}
      <div className="form__actions">
        <button type="button" className="button button--danger" disabled={pending} onClick={() => void confirm()}>
          {confirmLabel}
        </button>
        <button type="button" className="button button--quiet" disabled={pending} onClick={onClose}>
          취소
        </button>
      </div>
    </Modal>
  )
}
