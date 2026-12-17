import { Link } from 'react-router'
import { formatKst } from '../lib/format'
import { useSignatureTurns } from './api'
import { DashboardCard } from './DashboardCard'

/** 내 서명 차례: 대시보드에서 가장 크게 보이는 카드. 항목을 누르면 인계 상세로 간다. */
export function SignatureTurnsCard() {
  const query = useSignatureTurns()
  return (
    <DashboardCard
      title="내 서명 차례"
      query={query}
      className="dash-card--lead"
      isEmpty={(turns) => turns.length === 0}
      empty={<p className="empty-note">지금 서명할 차례가 없어요</p>}
    >
      {(turns) => (
        <ul className="dash-list">
          {turns.map((turn) => (
            <li key={turn.handoverId}>
              <Link to={`/handovers/${turn.handoverId}`} className="dash-item dash-item--lead">
                <span className="dash-item__title">{turn.space?.name}</span>
                <span className="dash-item__sub">{turn.group?.name}</span>
                <span className="dash-item__people">
                  인계자 {turn.assignor?.name} → 인수자 {turn.receiver?.name}
                </span>
                {turn.expiresAt && <span className="dash-item__time">{formatKst(turn.expiresAt)}까지</span>}
              </Link>
            </li>
          ))}
        </ul>
      )}
    </DashboardCard>
  )
}
