import { Link } from 'react-router'
import { useRecentNotifications, useUnreadCount } from '../notifications/api'
import { NotificationItem } from '../notifications/NotificationItem'
import { DashboardCard } from './DashboardCard'

/** 새 알림: 최신 5건과 안 읽은 수. */
export function RecentNotificationsCard() {
  const query = useRecentNotifications()
  const { data: unread } = useUnreadCount()
  return (
    <DashboardCard
      title="새 알림"
      query={query}
      meta={unread ? <span className="dash-card__meta">안 읽은 알림 {unread}건</span> : null}
      isEmpty={(items) => items.length === 0}
      empty={<p className="empty-note">새 알림이 없어요</p>}
    >
      {(items) => (
        <>
          <ul className="notification-list">
            {items.map((item) => (
              <NotificationItem key={item.id} notification={item} />
            ))}
          </ul>
          <Link to="/notifications" className="dash-card__more">
            알림 모두 보기
          </Link>
        </>
      )}
    </DashboardCard>
  )
}
