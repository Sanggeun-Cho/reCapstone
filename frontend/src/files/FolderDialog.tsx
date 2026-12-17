import { useState, type FormEvent } from 'react'
import { Field } from '../components/Field'
import { Modal } from '../components/Modal'
import { FormAlert } from '../components/Notices'
import { errorText } from '../lib/formErrors'
import { useCreateFolder } from './api'

/** 폴더 만들기 창. parentId가 null이면 최상위에 만든다. */
export function FolderDialog({ spaceId, parentId, onClose }: { spaceId: string; parentId: string | null; onClose: () => void }) {
  const create = useCreateFolder(spaceId, parentId)
  const [name, setName] = useState('')

  function submit(event: FormEvent) {
    event.preventDefault()
    create.mutate(name.trim(), { onSuccess: onClose })
  }

  return (
    <Modal title="폴더 만들기" busy={create.isPending} onClose={onClose}>
      <form className="form" onSubmit={submit} noValidate>
        {create.error != null && <FormAlert>{errorText(create.error)}</FormAlert>}
        <Field label="폴더 이름" value={name} onChange={(event) => setName(event.target.value)} />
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
