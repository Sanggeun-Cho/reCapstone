import { useState } from 'react'
import { Link, useParams } from 'react-router'
import type { components } from '../../api/schema'
import { QueryState } from '../../components/QueryState'
import { displayName, formatKst } from '../../lib/format'
import { useOperatorGet, useOperatorPage } from '../api'
import { ActionModal, type ActionInput } from '../common/ActionModal'
import { PagedResult } from '../common/PagedResult'
import { useOperatorAction } from '../common/useOperatorAction'

type Detail = components['schemas']['OperatorGroupDetailRes']
type History = components['schemas']['GroupHistoryRes']

const HISTORY_LABEL = { JOINED: '가입', LEFT: '탈퇴', REMOVED: '제거' } as const

/** 그룹 상세: 정보, 멤버, 스페이스, 멤버 이력, 보관 그룹 복구(정책 10.6, 10.7 제2항). */
export function AdminGroupDetailPage() {
  const { groupId = '' } = useParams()
  const query = useOperatorGet<Detail>(`/groups/${groupId}`)
  return (
    <QueryState query={query}>
      {(group) => (
        <>
          <h1 className="page-title">{group.name}</h1>
          <dl className="admin-info" aria-label="그룹 정보">
            <dt>OWNER</dt>
            <dd>{displayName(group.owner?.name, group.owner?.withdrawn)}</dd>
            <dt>생성자</dt>
            <dd>{group.creator ? displayName(group.creator.name, group.creator.withdrawn) : '-'}</dd>
            <dt>생성</dt>
            <dd>{group.createdAt ? formatKst(group.createdAt) : ''}</dd>
            <dt>상태</dt>
            <dd>{group.deletedAt ? '보관 중' : '사용 중'}</dd>
            {group.restoreDeadline && (
              <>
                <dt>복구 기한</dt>
                <dd>{formatKst(group.restoreDeadline)}</dd>
              </>
            )}
          </dl>
          {group.deletedAt && <Restore group={group} />}
          <h2 className="admin-section">멤버</h2>
          <div className="admin-table-wrap">
            <table className="admin-table" aria-label="멤버">
              <thead>
                <tr>
                  <th>이름</th>
                  <th>이메일</th>
                  <th>구분</th>
                  <th>가입</th>
                </tr>
              </thead>
              <tbody>
                {(group.members ?? []).map((member) => (
                  <tr key={member.userId}>
                    <td>
                      <Link to={`/admin/users/${member.userId}`}>{displayName(member.name, member.withdrawn)}</Link>
                    </td>
                    <td>{member.email}</td>
                    <td>{member.owner ? 'OWNER' : '멤버'}</td>
                    <td>{member.joinedAt ? formatKst(member.joinedAt) : ''}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
          <h2 className="admin-section">스페이스</h2>
          <div className="admin-table-wrap">
            <table className="admin-table" aria-label="스페이스">
              <thead>
                <tr>
                  <th>이름</th>
                  <th>담당자</th>
                  <th>진행 중 인계</th>
                </tr>
              </thead>
              <tbody>
                {(group.spaces ?? []).map((space) => (
                  <tr key={space.id}>
                    <td>
                      <Link to={`/admin/spaces/${space.id}`}>{space.name}</Link>
                    </td>
                    <td>{space.assignee ? displayName(space.assignee.name, space.assignee.withdrawn) : '-'}</td>
                    <td>
                      {space.ongoingHandover ? <Link to={`/admin/handovers/${space.ongoingHandover.id}`}>#{space.ongoingHandover.id}</Link> : '-'}
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
          <MemberHistory groupId={groupId} />
        </>
      )}
    </QueryState>
  )
}

function Restore({ group }: { group: Detail }) {
  const [open, setOpen] = useState(false)
  const run = useOperatorAction()
  async function submit(input: ActionInput) {
    await run('post', `/groups/${group.id}/restore`, input)
    setOpen(false)
  }
  return (
    <div className="form__actions">
      {group.ownerWithdrawn && <p className="field__error">OWNER가 탈퇴한 그룹이에요.</p>}
      <button type="button" className="button button--primary" onClick={() => setOpen(true)}>
        그룹 복구
      </button>
      {open && <ActionModal title="그룹 복구" confirmLabel="복구" onSubmit={submit} onClose={() => setOpen(false)} />}
    </div>
  )
}

function MemberHistory({ groupId }: { groupId: string }) {
  const [page, setPage] = useState(1)
  const query = useOperatorPage<History>(`/groups/${groupId}/member-history`, { page })
  return (
    <>
      <h2 className="admin-section">멤버 이력</h2>
      <PagedResult query={query} page={page} onPage={setPage} empty="멤버 이력이 없어요">
        {(rows) => (
          <div className="admin-table-wrap">
            <table className="admin-table" aria-label="멤버 이력">
              <thead>
                <tr>
                  <th>구분</th>
                  <th>멤버</th>
                  <th>처리자</th>
                  <th>시각</th>
                </tr>
              </thead>
              <tbody>
                {rows.map((row, index) => (
                  <tr key={index}>
                    <td>{row.type ? HISTORY_LABEL[row.type] : ''}</td>
                    <td>{displayName(row.user?.name, row.user?.withdrawn)}</td>
                    <td>{row.actor ? displayName(row.actor.name, row.actor.withdrawn) : '-'}</td>
                    <td>{row.occurredAt ? formatKst(row.occurredAt) : ''}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </PagedResult>
    </>
  )
}
