import { useState, type FormEvent } from 'react'
import { FormAlert } from '../components/Notices'
import { ErrorState, LoadingState } from '../components/QueryState'
import { errorText } from '../lib/formErrors'
import type { GroupMember } from '../groups/api'
import { displayName, formatKst } from '../lib/format'
import { useMembers } from '../members/api'
import { useAssignAssignee, useAssignmentChanges, type AssignmentChange } from '../spaces/api'
import { useSpaceContext } from '../spaces/spaceContext'
import { ForcedReassignModal } from './ForcedReassignModal'

const TYPE_LABEL: Record<NonNullable<AssignmentChange['type']>, string> = {
  INITIAL: '최초 지정',
  HANDOVER: '인계 완료',
  FORCED: '긴급 재지정',
  REFILL: '공석 충원',
}

/** 담당자 화면: 현재 담당자, 지정(OWNER, 담당자가 없을 때), 긴급 재지정(OWNER), 변경 이력(OWNER·담당자). */
export function AssigneePage() {
  const { spaceId, space, groupId, isOwner, isAssignee, locked } = useSpaceContext()
  const [reassigning, setReassigning] = useState(false)
  const canSee = isOwner || isAssignee
  const changes = useAssignmentChanges(spaceId, canSee)
  // 지정 목록과 긴급 재지정 창이 열릴 때 바로 보이도록 멤버를 미리 받아 둔다
  const members = useMembers(groupId, isOwner)

  if (!canSee) return <p className="sheet">담당자와 OWNER만 볼 수 있어요.</p>

  return (
    <div className="space-stack">
      <section className="sheet" aria-labelledby="assignee-title">
        <h2 id="assignee-title" className="sheet__title">
          담당자 정보
        </h2>
        <dl className="group-facts">
          <div>
            <dt>현재 담당자</dt>
            <dd>{space.assignee ? displayName(space.assignee.name) : '담당자 없음'}</dd>
          </div>
        </dl>
        {isOwner && !space.assignee && (members.isPending ? <LoadingState label="멤버를 불러오는 중" /> : <AssignForm spaceId={spaceId} members={members.data ?? []} locked={locked} />)}
        {isOwner && space.assignee && (
          <button type="button" className="button button--danger" onClick={() => setReassigning(true)}>
            긴급 재지정
          </button>
        )}
      </section>
      <section className="sheet" aria-labelledby="changes-title">
        <h2 id="changes-title" className="sheet__title">
          변경 이력
        </h2>
        {changes.isPending ? (
          <LoadingState label="이력을 불러오는 중" />
        ) : changes.isError ? (
          <ErrorState error={changes.error} onRetry={() => void changes.refetch()} />
        ) : changes.data.length === 0 ? (
          <p>변경 이력이 없어요</p>
        ) : (
          <div className="table-wrap">
            <table className="table" aria-label="담당자 변경 이력">
              <thead>
                <tr>
                  <th scope="col">일시</th>
                  <th scope="col">구분</th>
                  <th scope="col">이전</th>
                  <th scope="col">이후</th>
                  <th scope="col">실행자</th>
                  <th scope="col">사유</th>
                </tr>
              </thead>
              <tbody>
                {sortByTime(changes.data).map((change) => (
                  <tr key={change.id}>
                    <td>{change.occurredAt ? formatKst(change.occurredAt) : ''}</td>
                    <td>{change.type ? TYPE_LABEL[change.type] : ''}</td>
                    <td>{person(change.from)}</td>
                    <td>{person(change.to)}</td>
                    <td>{person(change.actor)}</td>
                    <td>{change.reason ?? ''}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </section>
      {reassigning && <ForcedReassignModal spaceId={spaceId} groupId={groupId} currentAssigneeId={space.assignee?.id} onClose={() => setReassigning(false)} />}
    </div>
  )
}

function sortByTime(changes: AssignmentChange[]) {
  return [...changes].sort((a, b) => Date.parse(a.occurredAt ?? '') - Date.parse(b.occurredAt ?? ''))
}

function person(ref: AssignmentChange['from']) {
  return ref ? displayName(ref.name, ref.withdrawn) : '-'
}

function AssignForm({ spaceId, members, locked }: { spaceId: string; members: GroupMember[]; locked: boolean }) {
  const assign = useAssignAssignee(spaceId)
  const [userId, setUserId] = useState('')

  function submit(event: FormEvent) {
    event.preventDefault()
    if (userId === '') return
    assign.mutate(Number(userId))
  }

  return (
    <form className="form" onSubmit={submit}>
      {assign.error != null && <FormAlert>{errorText(assign.error)}</FormAlert>}
      <div className="field">
        <label className="field__label" htmlFor="assignee-select">
          담당자
        </label>
        <select id="assignee-select" className="input" value={userId} onChange={(event) => setUserId(event.target.value)}>
          <option value="">선택</option>
          {members.map((member) => (
            <option key={member.userId} value={member.userId}>
              {member.name}
            </option>
          ))}
        </select>
      </div>
      <div className="form__actions">
        <button type="submit" className="button button--primary" disabled={userId === '' || assign.isPending || locked}>
          지정
        </button>
      </div>
    </form>
  )
}
