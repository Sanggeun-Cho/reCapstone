import { useState, type FormEvent } from 'react'
import { Link } from 'react-router'
import { Field } from '../components/Field'
import { Modal } from '../components/Modal'
import { FormAlert } from '../components/Notices'
import { ErrorState, LoadingState } from '../components/QueryState'
import { useGroupContext } from '../groups/groupContext'
import { errorText, fieldErrorsOf, needsAlert } from '../lib/formErrors'
import { displayName } from '../lib/format'
import { useCreateSpace, useGroupSpaces } from './api'
import './spaces.css'

/** 그룹의 스페이스 목록과 만들기. 목록은 OWNER만 볼 수 있다(정책 4.3). */
export function SpaceListPage() {
  const { isOwner } = useGroupContext()
  if (!isOwner) {
    return (
      <section className="sheet">
        <h2 className="sheet__title">스페이스</h2>
        <p>그룹 OWNER만 스페이스 목록을 볼 수 있어요.</p>
        <Link to="/me/spaces" className="button button--secondary">
          내 스페이스
        </Link>
      </section>
    )
  }
  return <OwnerSpaceList />
}

function OwnerSpaceList() {
  const { groupId } = useGroupContext()
  const [page, setPage] = useState(1)
  const [creating, setCreating] = useState(false)
  const spaces = useGroupSpaces(groupId, page)

  return (
    <section className="sheet" aria-labelledby="spaces-title">
      <div className="list-head">
        <h2 id="spaces-title" className="sheet__title">
          스페이스
        </h2>
        <button type="button" className="button button--primary" onClick={() => setCreating(true)}>
          스페이스 만들기
        </button>
      </div>
      {spaces.isPending ? (
        <LoadingState label="스페이스를 불러오는 중" />
      ) : spaces.isError ? (
        <ErrorState error={spaces.error} onRetry={() => void spaces.refetch()} />
      ) : (spaces.data.content ?? []).length === 0 ? (
        <p>스페이스가 없어요</p>
      ) : (
        <>
          <div className="table-wrap">
            <table className="table" aria-label="스페이스 목록">
              <thead>
                <tr>
                  <th scope="col">이름</th>
                  <th scope="col">담당자</th>
                  <th scope="col">상태</th>
                </tr>
              </thead>
              <tbody>
                {(spaces.data.content ?? []).map((space) => (
                  <tr key={space.id}>
                    <td>
                      <Link to={`/spaces/${space.id}`}>{space.name}</Link>
                    </td>
                    <td>{space.assignee ? displayName(space.assignee.name) : '없음'}</td>
                    <td>{[space.ongoingHandoverId ? '인계 중' : '', space.deletionPending ? '삭제 요청 중' : ''].filter(Boolean).join(', ') || '-'}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
          {(spaces.data.totalPages ?? 1) > 1 && (
            <div className="form__actions">
              <button type="button" className="button button--quiet" disabled={page <= 1} onClick={() => setPage(page - 1)}>
                이전
              </button>
              <button type="button" className="button button--quiet" disabled={page >= (spaces.data.totalPages ?? 1)} onClick={() => setPage(page + 1)}>
                다음
              </button>
            </div>
          )}
        </>
      )}
      {creating && <CreateSpaceModal groupId={groupId} onClose={() => setCreating(false)} />}
    </section>
  )
}

function CreateSpaceModal({ groupId, onClose }: { groupId: string; onClose: () => void }) {
  const create = useCreateSpace(groupId)
  const [name, setName] = useState('')

  function submit(event: FormEvent) {
    event.preventDefault()
    create.mutate(name, { onSuccess: onClose })
  }

  return (
    <Modal title="스페이스 만들기" busy={create.isPending} onClose={onClose}>
      <form className="form" onSubmit={submit} noValidate>
        {needsAlert(create.error, ['name']) && <FormAlert>{errorText(create.error)}</FormAlert>}
        <Field label="스페이스 이름" value={name} error={fieldErrorsOf(create.error).name} onChange={(event) => setName(event.target.value)} />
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
