import { useIsMobile } from '../hooks/useIsMobile'
import { InvitationsCard } from './InvitationsCard'
import { OngoingHandoverCard } from './OngoingHandoverCard'
import { RecentNotificationsCard } from './RecentNotificationsCard'
import { RecentSpacesCard } from './RecentSpacesCard'
import { SignatureTurnsCard } from './SignatureTurnsCard'
import './dashboard.css'

/** 첫 화면: 지금 해야 할 일을 카드로 모아 보여 준다. 모바일 폭에서는 한 열로 쌓인다. */
export function DashboardPage() {
  const isMobile = useIsMobile()
  return (
    <section>
      <h1 className="page-title">대시보드</h1>
      <div className="dashboard" data-layout={isMobile ? 'stack' : 'grid'}>
        <SignatureTurnsCard />
        <InvitationsCard />
        <OngoingHandoverCard />
        <RecentNotificationsCard />
        <RecentSpacesCard />
      </div>
    </section>
  )
}
