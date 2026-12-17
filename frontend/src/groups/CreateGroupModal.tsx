import { useState, type FormEvent } from 'react'
import { Field } from '../components/Field'
import { Modal } from '../components/Modal'
import { FormAlert } from '../components/Notices'
import { errorText, fieldErrorsOf, needsAlert } from '../lib/formErrors'
import { useCreateGroup } from './api'

/** 그룹 만들기 창. 이름 오류(400)는 입력 칸 아래에 보인다. */
export function CreateGroupModal({ onClose }: { onClose: () => void }) {
  const [name, setName] = useState('')
  const create = useCreateGroup()

  function submit(event: FormEvent) {
    event.preventDefault()
    create.mutate(name, { onSuccess: onClose })
  }

  return (
    <Modal title="그룹 만들기" busy={create.isPending} onClose={onClose}>
      <form className="form" onSubmit={submit} noValidate>
        {needsAlert(create.error, ['name']) && <FormAlert>{errorText(create.error)}</FormAlert>}
        <Field label="그룹 이름" value={name} error={fieldErrorsOf(create.error).name} onChange={(event) => setName(event.target.value)} />
        <div className="form__actions">
          <button type="submit" className="button button--primary" disabled={create.isPending}>
            만들기
          </button>
          <button type="button" className="button button--quiet" disabled={create.isPending} onClick={onClose}>
            취소
          </button>
        </div>
      </form>
    </Modal>
  )
}
