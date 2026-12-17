import { useState, type FormEvent } from 'react'
import { Link } from 'react-router'
import { Field } from '../components/Field'
import { FormAlert } from '../components/Notices'
import { errorText, fieldErrorsOf, needsAlert } from '../lib/formErrors'
import { useRenameGroup } from './api'
import { useGroupContext } from './groupContext'

/** 그룹 개요: 이름 수정(OWNER), 멤버 수·OWNER, 스페이스 목록 링크. */
export function GroupDetailPage() {
  const { groupId, group, isOwner } = useGroupContext()
  const [editing, setEditing] = useState(false)
  const [name, setName] = useState(group.name ?? '')
  const rename = useRenameGroup(groupId)

  function submit(event: FormEvent) {
    event.preventDefault()
    rename.mutate(name, { onSuccess: () => setEditing(false) })
  }

  return (
    <div className="group-body">
      <section className="sheet" aria-labelledby="group-info">
        <h2 id="group-info" className="sheet__title">
          그룹 정보
        </h2>
        <dl className="group-facts">
          <div>
            <dt>OWNER</dt>
            <dd>{group.owner?.name}</dd>
          </div>
          <div>
            <dt>멤버</dt>
            <dd>{group.memberCount}명</dd>
          </div>
        </dl>
        {isOwner &&
          (editing ? (
            <form className="form group-rename" onSubmit={submit} noValidate>
              {needsAlert(rename.error, ['name']) && <FormAlert>{errorText(rename.error)}</FormAlert>}
              <Field label="그룹 이름" value={name} error={fieldErrorsOf(rename.error).name} onChange={(event) => setName(event.target.value)} />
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
              onClick={() => {
                setName(group.name ?? '')
                rename.reset()
                setEditing(true)
              }}
            >
              이름 수정
            </button>
          ))}
      </section>
      <section className="sheet" aria-labelledby="group-spaces">
        <h2 id="group-spaces" className="sheet__title">
          스페이스
        </h2>
        <Link to={isOwner ? `/groups/${groupId}/spaces` : '/me/spaces'} className="button button--secondary">
          {isOwner ? '스페이스 목록' : '내 스페이스'}
        </Link>
      </section>
    </div>
  )
}
