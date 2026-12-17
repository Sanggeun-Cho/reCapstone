import { messageOf } from '../api/errorMessages'
import { QueryState } from '../components/QueryState'
import { useMarkAllRead, useNotificationList, useUnreadCount } from './api'
import { NotificationItem } from './NotificationItem'
import './notifications.css'

/** 알림 목록: 최신부터 20건씩, "더 보기"로 이어 붙인다. */
export function NotificationsPage() {
  const list = useNotificationList()
  const unread = useUnreadCount()
  const markAll = useMarkAllRead()
  // 배지용 안 읽은 수 조회가 실패해도 불러온 목록에 안 읽은 알림이 있으면 쓸 수 있게 한다
  const hasUnread = Boolean(unread.data) || Boolean(list.data?.pages.some((page) => page.items?.some((item) => !item.read)))

  return (
    <section>
      <div className="page-head">
        <h1 className="page-title">알림</h1>
        <button type="button" className="button button--secondary" disabled={!hasUnread || markAll.isPending} onClick={() => markAll.mutate()}>
          모두 읽음
        </button>
      </div>
      {markAll.isError && (
        <p className="field__error" role="alert">
          {messageOf(markAll.error)}
        </p>
      )}
      <QueryState query={list}>
        {(data) => {
          const items = data.pages.flatMap((page) => page.items ?? [])
          if (items.length === 0) return <p className="empty-note">아직 받은 알림이 없어요</p>
          return (
            <>
              <ul className="notification-list sheet">
                {items.map((item) => (
                  <NotificationItem key={item.id} notification={item} quickRead />
                ))}
              </ul>
              {list.hasNextPage && (
                <button type="button" className="button button--secondary notification-more" disabled={list.isFetchingNextPage} onClick={() => void list.fetchNextPage()}>
                  더 보기
                </button>
              )}
              {list.isFetchNextPageError && (
                <p className="field__error" role="alert">
                  {messageOf(list.error)}
                </p>
              )}
            </>
          )
        }}
      </QueryState>
    </section>
  )
}
