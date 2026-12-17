import { useState, type FormEvent } from 'react'
import { Field } from '../components/Field'
import { Modal } from '../components/Modal'
import { FormAlert } from '../components/Notices'
import { errorText } from '../lib/formErrors'
import { useRenameItem, type DriveItem } from './api'

/** 파일·폴더 이름 변경 창. */
export function RenameDialog({ spaceId, item, onClose }: { spaceId: string; item: DriveItem; onClose: () => void }) {
  const rename = useRenameItem(spaceId, item.id ?? 0)
  const [name, setName] = useState(item.name ?? '')

  function submit(event: FormEvent) {
    event.preventDefault()
    rename.mutate(name.trim(), { onSuccess: onClose })
  }

  return (
    <Modal title="이름 변경" busy={rename.isPending} onClose={onClose}>
      <form className="form" onSubmit={submit} noValidate>
        {rename.error != null && <FormAlert>{errorText(rename.error)}</FormAlert>}
        <Field label="새 이름" value={name} onChange={(event) => setName(event.target.value)} />
        <div className="form__actions">
          <button type="submit" className="button button--primary" disabled={rename.isPending}>
            변경
          </button>
          <button type="button" className="button button--quiet" disabled={rename.isPending} onClick={onClose}>
            취소
          </button>
        </div>
      </form>
    </Modal>
  )
}
