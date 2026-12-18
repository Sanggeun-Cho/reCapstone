import { useState } from 'react'
import { Link, useParams } from 'react-router'
import type { components } from '../../api/schema'
import { QueryState } from '../../components/QueryState'
import { displayName, formatKst } from '../../lib/format'
import { useOperatorGet, useOperatorPage } from '../api'
import { ActionModal, type ActionInput } from '../common/ActionModal'
import { PagedResult } from '../common/PagedResult'
import { useOperatorAction } from '../common/useOperatorAction'
import { CHANGE_TYPE_LABEL, handoverStatusText } from '../labels'

type Space = components['schemas']['OperatorSpaceDetailRes']
type Group = components['schemas']['OperatorGroupDetailRes']
type Change = components['schemas']['SpaceAssignmentChangeRes']
type Summary = components['schemas']['HandoverSummaryRes']

/** 스페이스 상세: 정보, 담당자 지정·비우기, 보관 스페이스 복구, 담당자 변경 이력, 인계 기록(정책 10.6, 10.7 제3항·제5항). */
export function OperatorSpacePage() {
  const { spaceId = '' } = useParams()
  const query = useOperatorGet<Space>(`/spaces/${spaceId}`)
  return (
    <QueryState query={query}>
      {(space) => {
        const groupArchived = Boolean(space.group?.deletedAt)
        return (
          <>
            <h1 className="page-title">{space.name}</h1>
            <dl className="admin-info" aria-label="스페이스 정보">
              <dt>그룹</dt>
              <dd>
                {space.group && <Link to={`/admin/groups/${space.group.id}`}>{space.group.name}</Link>}{' '}
                {groupArchived && <span className="field__error">그룹이 보관 중이에요</span>}
              </dd>
              <dt>담당자</dt>
              <dd>{space.assignee ? displayName(space.assignee.name, space.assignee.withdrawn) : '담당자 없음'}</dd>
              <dt>상태</dt>
              <dd>{space.deletedAt || groupArchived ? '보관 중' : '사용 중'}</dd>
              {space.restoreDeadline && (
                <>
                  <dt>복구 기한</dt>
                  <dd>{formatKst(space.restoreDeadline)}</dd>
                </>
              )}
              <dt>생성</dt>
              <dd>{space.createdAt ? formatKst(space.createdAt) : ''}</dd>
            </dl>
            {space.deletedAt && <Restore space={space} />}
            {!space.deletedAt && !groupArchived && space.group?.id !== undefined && <Assignee space={space} groupId={space.group.id} />}
            <p>
              <Link to={`/admin/spaces/${spaceId}/chat-archives`}>지워진 대화 기록</Link>
            </p>
            <Changes spaceId={spaceId} />
            <Handovers spaceId={spaceId} />
          </>
        )
      }}
    </QueryState>
  )
}

function Restore({ space }: { space: Space }) {
  const [open, setOpen] = useState(false)
  const run = useOperatorAction()
  async function submit(input: ActionInput) {
    await run('post', `/spaces/${space.id}/restore`, input)
    setOpen(false)
  }
  return (
    <div className="form__actions">
      <button type="button" className="button button--primary" onClick={() => setOpen(true)}>
        스페이스 복구
      </button>
      {open && <ActionModal title="스페이스 복구" confirmLabel="복구" onSubmit={submit} onClose={() => setOpen(false)} />}
    </div>
  )
}

/** 담당자는 그룹 멤버 중에서 고른다(탈퇴한 멤버 제외). userId 없이 보내면 비운다. */
function Assignee({ space, groupId }: { space: Space; groupId: number }) {
  const group = useOperatorGet<Group>(`/groups/${groupId}`)
  const [selected, setSelected] = useState('')
  const [mode, setMode] = useState<'assign' | 'clear' | null>(null)
  const run = useOperatorAction()
  const members = (group.data?.members ?? []).filter((member) => !member.withdrawn)

  async function submit(input: ActionInput) {
    await run('put', `/spaces/${space.id}/assignee`, input, mode === 'assign' ? { userId: Number(selected) } : {})
    setMode(null)
    setSelected('')
  }

  return (
    <div className="admin-filter">
      <label className="admin-select">
        <span className="field__label">새 담당자</span>
        <select className="input" value={selected} onChange={(event) => setSelected(event.target.value)}>
          <option value="">선택</option>
          {members.map((member) => (
            <option key={member.userId} value={member.userId}>
              {member.name}
            </option>
          ))}
        </select>
      </label>
      <button type="button" className="button button--primary" disabled={selected === ''} onClick={() => setMode('assign')}>
        담당자 지정
      </button>
      {space.assignee && (
        <button type="button" className="button button--danger" onClick={() => setMode('clear')}>
          담당자 비우기
        </button>
      )}
      {mode && (
        <ActionModal
          title={mode === 'assign' ? '담당자 지정' : '담당자 비우기'}
          confirmLabel={mode === 'assign' ? '지정' : '비우기'}
          onSubmit={submit}
          onClose={() => setMode(null)}
        />
      )}
    </div>
  )
}

function Changes({ spaceId }: { spaceId: string }) {
  const [page, setPage] = useState(1)
  const query = useOperatorPage<Change>(`/spaces/${spaceId}/assignment-changes`, { page })
  return (
    <>
      <h2 className="admin-section">담당자 변경 이력</h2>
      <PagedResult query={query} page={page} onPage={setPage} empty="변경 이력이 없어요">
        {(rows) => (
          <div className="admin-table-wrap">
            <table className="admin-table" aria-label="담당자 변경 이력">
              <thead>
                <tr>
                  <th>구분</th>
                  <th>이전</th>
                  <th>새 담당자</th>
                  <th>사유</th>
                  <th>시각</th>
                </tr>
              </thead>
              <tbody>
                {rows.map((row) => (
                  <tr key={row.id}>
                    <td>{row.type ? CHANGE_TYPE_LABEL[row.type] : ''}</td>
                    <td>{row.from ? displayName(row.from.name, row.from.withdrawn) : '-'}</td>
                    <td>{row.to ? displayName(row.to.name, row.to.withdrawn) : '-'}</td>
                    <td>{row.reason}</td>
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

function Handovers({ spaceId }: { spaceId: string }) {
  const [page, setPage] = useState(1)
  const query = useOperatorPage<Summary>(`/spaces/${spaceId}/handovers`, { page })
  return (
    <>
      <h2 className="admin-section">인계</h2>
      <PagedResult query={query} page={page} onPage={setPage} empty="인계 기록이 없어요">
        {(rows) => (
          <div className="admin-table-wrap">
            <table className="admin-table" aria-label="인계 기록">
              <thead>
                <tr>
                  <th>번호</th>
                  <th>인계자</th>
                  <th>인수자</th>
                  <th>상태</th>
                  <th>시작</th>
                </tr>
              </thead>
              <tbody>
                {rows.map((row) => (
                  <tr key={row.id}>
                    <td>
                      <Link to={`/admin/handovers/${row.id}`}>#{row.id}</Link>
                    </td>
                    <td>{displayName(row.assignor?.name, row.assignor?.withdrawn)}</td>
                    <td>{displayName(row.receiver?.name, row.receiver?.withdrawn)}</td>
                    <td>{handoverStatusText(row.status, row.cancelReason)}</td>
                    <td>{row.startedAt ? formatKst(row.startedAt) : ''}</td>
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
