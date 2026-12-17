import { useState, type FormEvent } from 'react'
import { FormAlert } from '../../components/Notices'
import { Modal } from '../../components/Modal'
import { errorText } from '../../lib/formErrors'
import { isStale, useRefetchHandover, useReject } from '../api'

const MAX = 500

interface Props {
  handoverId: string
  onClose: () => void
  /** 차례가 아니거나 끝난 인계(409). 창은 닫히고 호출한 쪽이 안내를 보인다 */
  onStale: (error: unknown) => void
}

/** 거부 사유 창(정책 5.4). 사유는 1~500자 필수다. */
export function RejectModal({ handoverId, onClose, onStale }: Props) {
  const reject = useReject(handoverId)
  const refetch = useRefetchHandover(handoverId)
  const [reason, setReason] = useState('')
  const [problem, setProblem] = useState<string | null>(null)

  async function submit(event: FormEvent) {
    event.preventDefault()
    const text = reason.trim()
    if (text === '') return setProblem('거부 사유를 입력해 주세요')
    if (text.length > MAX) return setProblem(`${MAX}자 이내로 입력해 주세요`)
    setProblem(null)
    try {
      await reject.mutateAsync(text)
      onClose()
    } catch (error) {
      if (!isStale(error)) return setProblem(errorText(error))
      void refetch()
      onStale(error)
    }
  }

  return (
    <Modal title="거부" busy={reject.isPending} onClose={onClose}>
      <form className="form" onSubmit={(event) => void submit(event)} noValidate>
        {problem && <FormAlert>{problem}</FormAlert>}
        <div className="field">
          <label className="field__label" htmlFor="reject-reason">
            거부 사유
          </label>
          <textarea id="reject-reason" className="input" rows={4} value={reason} onChange={(event) => setReason(event.target.value)} />
          <p className="field__hint">
            {reason.length}/{MAX}
          </p>
        </div>
        <div className="form__actions">
          <button type="submit" className="button button--danger" disabled={reject.isPending}>
            거부
          </button>
          <button type="button" className="button button--quiet" disabled={reject.isPending} onClick={onClose}>
            취소
          </button>
        </div>
      </form>
    </Modal>
  )
}
