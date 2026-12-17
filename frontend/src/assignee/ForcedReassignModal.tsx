import { useState, type FormEvent } from 'react'
import { Field } from '../components/Field'
import { Modal } from '../components/Modal'
import { FormAlert } from '../components/Notices'
import { errorText } from '../lib/formErrors'
import { useMembers } from '../members/api'
import { useForceReassign } from '../spaces/api'

interface Props {
  spaceId: string
  groupId: string
  /** 현재 담당자는 새 담당자 목록에서 뺀다 */
  currentAssigneeId: number | undefined
  onClose: () => void
}

/** 긴급 재지정(정책 3.3): 사유는 필수이고, 새 담당자를 고르지 않으면 담당자가 빈다. 진행 중 인계는 취소된다. */
export function ForcedReassignModal({ spaceId, groupId, currentAssigneeId, onClose }: Props) {
  const members = useMembers(groupId)
  const reassign = useForceReassign(spaceId)
  const [userId, setUserId] = useState('')
  const [reason, setReason] = useState('')
  const [reasonError, setReasonError] = useState<string>()

  function submit(event: FormEvent) {
    event.preventDefault()
    if (!members.isSuccess) return
    const trimmed = reason.trim()
    if (trimmed === '') {
      setReasonError('사유를 입력해 주세요.')
      return
    }
    setReasonError(undefined)
    reassign.mutate({ ...(userId ? { userId: Number(userId) } : {}), reason: trimmed }, { onSuccess: onClose })
  }

  return (
    <Modal title="긴급 재지정" description="진행 중인 인계가 있으면 취소돼요." busy={reassign.isPending} onClose={onClose}>
      <form className="form" onSubmit={submit} noValidate>
        {reassign.error != null && <FormAlert>{errorText(reassign.error)}</FormAlert>}
        {members.isError && <FormAlert>{errorText(members.error)}</FormAlert>}
        <Field label="사유" maxLength={500} value={reason} error={reasonError} onChange={(event) => setReason(event.target.value)} />
        <div className="field">
          <label className="field__label" htmlFor="forced-assignee">
            새 담당자
          </label>
          <select id="forced-assignee" className="input" value={userId} onChange={(event) => setUserId(event.target.value)}>
            <option value="">담당자 없음</option>
            {(members.data ?? [])
              .filter((member) => member.userId !== currentAssigneeId)
              .map((member) => (
              <option key={member.userId} value={member.userId}>
                {member.name}
              </option>
            ))}
          </select>
        </div>
        <div className="form__actions">
          <button type="submit" className="button button--danger" disabled={reassign.isPending || !members.isSuccess}>
            재지정
          </button>
          <button type="button" className="button button--quiet" disabled={reassign.isPending} onClick={onClose}>
            취소
          </button>
        </div>
      </form>
    </Modal>
  )
}
