import { useUnreadCount } from './api'

/** 안 읽은 알림 수 배지. 0건이거나 조회에 실패하면 아무것도 그리지 않는다(부가 정보라 화면을 막지 않는다). */
export function UnreadBadge() {
  const { data: count } = useUnreadCount()
  if (!count) return null
  return (
    <span className="unread-badge" aria-label={`안 읽은 알림 ${count}건`}>
      {count > 99 ? '99+' : count}
    </span>
  )
}
