import { Link } from 'react-router'
import { LoadingState, ErrorState } from '../components/QueryState'
import { useGroupContext } from '../groups/groupContext'
import { displayName, formatKst } from '../lib/format'
import type { GroupHistory } from '../groups/api'
import { useMemberHistory } from './api'

const TYPE_LABELS: Record<NonNullable<GroupHistory['type']>, string> = { JOINED: '가입', LEFT: '탈퇴', REMOVED: '제거' }

function personName(ref: GroupHistory['user']): string {
  if (!ref) return ''
  return displayName(ref.name, ref.withdrawn)
}

/** 멤버 이력: 가입·탈퇴·제거를 시간순으로(서버가 오래된 순으로 준다). */
export function MemberHistoryPage() {
  const { groupId, isOwner } = useGroupContext()
  // 이력은 OWNER만 볼 수 있다(서버가 MANAGE 권한으로 막는다). 일반 멤버는 요청 없이 안내만 보인다
  const history = useMemberHistory(groupId, isOwner)

  if (!isOwner) return <p className="notice">멤버 이력은 OWNER만 볼 수 있어요.</p>

  return (
    <section className="sheet" aria-labelledby="history-title">
      <div className="list-head">
        <h2 id="history-title" className="sheet__title">
          멤버 이력
        </h2>
        <Link to={`/groups/${groupId}/members`} className="button button--secondary">
          멤버 목록으로
        </Link>
      </div>
      {history.isPending ? (
        <LoadingState label="이력을 불러오는 중" />
      ) : history.isError ? (
        <ErrorState error={history.error} onRetry={() => void history.refetch()} />
      ) : history.data.length === 0 ? (
        <p className="group-note">멤버 이력이 아직 없어요</p>
      ) : (
        <div className="table-wrap">
          <table className="table" aria-label="멤버 이력">
            <thead>
              <tr>
                <th scope="col">일시</th>
                <th scope="col">사건</th>
                <th scope="col">대상</th>
                <th scope="col">처리한 사람</th>
              </tr>
            </thead>
            <tbody>
              {history.data.map((event, index) => (
                <tr key={index}>
                  <td>{event.occurredAt ? formatKst(event.occurredAt) : ''}</td>
                  <td>{event.type ? TYPE_LABELS[event.type] : ''}</td>
                  <td>{personName(event.user)}</td>
                  <td>{personName(event.actor)}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
    </section>
  )
}
