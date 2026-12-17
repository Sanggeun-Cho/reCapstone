import { useState } from 'react'
import { Link } from 'react-router'
import { LoadingState, ErrorState } from '../components/QueryState'
import { useGroups } from './api'
import { CreateGroupModal } from './CreateGroupModal'
import './groups.css'

/** 내 그룹 목록 + 그룹 만들기. 모바일에서도 쓴다. */
export function GroupListPage() {
  const groups = useGroups()
  const [creating, setCreating] = useState(false)
  const items = groups.data?.pages.flatMap((page) => page.items ?? []) ?? []

  return (
    <section>
      <div className="list-head">
        <h1 className="page-title">그룹</h1>
        <div className="list-head__actions">
          <Link to="/invitations" className="button button--secondary">
            받은 초대
          </Link>
          <button type="button" className="button button--primary" onClick={() => setCreating(true)}>
            그룹 만들기
          </button>
        </div>
      </div>
      {groups.isPending ? (
        <LoadingState label="그룹을 불러오는 중" />
      ) : groups.isError && !groups.isFetchNextPageError ? (
        <ErrorState error={groups.error} onRetry={() => void groups.refetch()} />
      ) : items.length === 0 ? (
        <div className="sheet group-empty">
          <p className="group-empty__title">아직 속한 그룹이 없어요</p>
          <p>그룹을 만들거나, 받은 초대를 수락하면 여기에 나타나요.</p>
        </div>
      ) : (
        <>
          <ul className="group-list" aria-label="내 그룹">
            {items.map((group) => (
              <li key={group.id}>
                <Link to={`/groups/${group.id}`} className="sheet group-card">
                  <span className="group-card__name">{group.name}</span>
                  <span className={group.owner ? 'badge group-role group-role--owner' : 'badge group-role'}>{group.owner ? 'OWNER' : '멤버'}</span>
                </Link>
              </li>
            ))}
          </ul>
          {groups.isFetchNextPageError && (
            <p className="notice notice--error" role="alert">
              다음 그룹을 불러오지 못했어요. 다시 시도해 주세요.
            </p>
          )}
          {groups.hasNextPage && (
            <button type="button" className="button button--secondary" disabled={groups.isFetchingNextPage} onClick={() => void groups.fetchNextPage()}>
              더 보기
            </button>
          )}
        </>
      )}
      {creating && <CreateGroupModal onClose={() => setCreating(false)} />}
    </section>
  )
}
