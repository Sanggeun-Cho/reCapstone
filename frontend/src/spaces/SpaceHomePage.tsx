import { useState, type FormEvent } from 'react'
import { Field } from '../components/Field'
import { FormAlert } from '../components/Notices'
import { errorText, fieldErrorsOf, needsAlert } from '../lib/formErrors'
import { displayName } from '../lib/format'
import { useRenameSpace } from './api'
import { useSpaceContext } from './spaceContext'

/** 스페이스 홈: 그룹·담당자와 이름 수정(OWNER, 인계 중에는 비활성). */
export function SpaceHomePage() {
  const { spaceId, space, isOwner, locked } = useSpaceContext()
  const [editing, setEditing] = useState(false)
  const [name, setName] = useState(space.name ?? '')
  const rename = useRenameSpace(spaceId)

  function submit(event: FormEvent) {
    event.preventDefault()
    rename.mutate(name, { onSuccess: () => setEditing(false) })
  }

  return (
    <section className="sheet" aria-labelledby="space-info">
      <h2 id="space-info" className="sheet__title">
        스페이스 정보
      </h2>
      <dl className="group-facts">
        <div>
          <dt>그룹</dt>
          <dd>{space.group?.name}</dd>
        </div>
        <div>
          <dt>담당자</dt>
          <dd>{space.assignee ? displayName(space.assignee.name) : '담당자 없음'}</dd>
        </div>
      </dl>
      {isOwner &&
        (editing ? (
          <form className="form group-rename" onSubmit={submit} noValidate>
            {needsAlert(rename.error, ['name']) && <FormAlert>{errorText(rename.error)}</FormAlert>}
            <Field label="스페이스 이름" value={name} error={fieldErrorsOf(rename.error).name} onChange={(event) => setName(event.target.value)} />
            <div className="form__actions">
              <button type="submit" className="button button--primary" disabled={rename.isPending}>
                저장
              </button>
              <button type="button" className="button button--quiet" disabled={rename.isPending} onClick={() => setEditing(false)}>
                취소
              </button>
            </div>
          </form>
        ) : (
          <button
            type="button"
            className="button button--secondary"
            disabled={locked}
            onClick={() => {
              setName(space.name ?? '')
              rename.reset()
              setEditing(true)
            }}
          >
            이름 수정
          </button>
        ))}
    </section>
  )
}
