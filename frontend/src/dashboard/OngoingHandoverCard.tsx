import { Link } from 'react-router'
import { formatKst } from '../lib/format'
import { useDashboardSpaces, type MySpace } from './api'
import { DashboardCard } from './DashboardCard'
import { HANDOVER_STATUS_LABEL } from './labels'

type Ongoing = MySpace & { ongoingHandover: NonNullable<MySpace['ongoingHandover']> }

const hasOngoing = (space: MySpace): space is Ongoing => space.ongoingHandover?.id !== undefined

/** 진행 중인 인계: 내 스페이스 중 인계가 진행 중인 것을 기한 순으로 보여 준다. */
export function OngoingHandoverCard() {
  const query = useDashboardSpaces('DEADLINE')
  return (
    <DashboardCard
      title="진행 중인 인계"
      query={query}
      isEmpty={(spaces) => !spaces.some(hasOngoing)}
      empty={<p className="empty-note">진행 중인 인계가 없어요</p>}
    >
      {(spaces) => (
        <ul className="dash-list">
          {spaces.filter(hasOngoing).map((space) => (
            <li key={space.id}>
              <Link to={`/handovers/${space.ongoingHandover.id}`} className="dash-item">
                <span className="dash-item__title">{space.name}</span>
                <span className="dash-item__sub">{space.group?.name}</span>
                <span className="dash-item__status">{space.ongoingHandover.status && HANDOVER_STATUS_LABEL[space.ongoingHandover.status]}</span>
                {space.ongoingHandover.expiresAt && <span className="dash-item__time">{formatKst(space.ongoingHandover.expiresAt)}까지</span>}
              </Link>
            </li>
          ))}
        </ul>
      )}
    </DashboardCard>
  )
}
