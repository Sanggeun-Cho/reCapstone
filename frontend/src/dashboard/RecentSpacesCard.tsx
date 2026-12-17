import { Link } from 'react-router'
import { useDashboardSpaces } from './api'
import { DashboardCard } from './DashboardCard'

const ROLE_LABEL = { ASSIGNEE: '담당자', RECEIVER: '인수자' } as const

/** 최근 스페이스: 내가 담당자이거나 인수자인 스페이스를 최근 만든 순으로. */
export function RecentSpacesCard() {
  const query = useDashboardSpaces('RECENT')
  return (
    <DashboardCard
      title="최근 스페이스"
      query={query}
      isEmpty={(spaces) => spaces.length === 0}
      empty={
        <>
          <p className="empty-note">아직 스페이스가 없어요</p>
          <Link to="/groups" className="button button--secondary">
            그룹 만들기
          </Link>
        </>
      }
    >
      {(spaces) => (
        <ul className="dash-list">
          {spaces.map((space) => (
            <li key={space.id}>
              <Link to={`/spaces/${space.id}`} className="dash-item">
                <span className="dash-item__title">{space.name}</span>
                <span className="dash-item__sub">{space.group?.name}</span>
                {space.myRole && <span className="dash-item__status">{ROLE_LABEL[space.myRole]}</span>}
              </Link>
            </li>
          ))}
        </ul>
      )}
    </DashboardCard>
  )
}
