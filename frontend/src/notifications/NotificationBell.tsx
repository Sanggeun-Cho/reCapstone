import { useEffect, useRef, useState } from 'react'
import { Link, useLocation } from 'react-router'
import { QueryState } from '../components/QueryState'
import { useRecentNotifications } from './api'
import { NotificationItem } from './NotificationItem'
import { UnreadBadge } from './UnreadBadge'
import './notifications.css'

/** 헤더의 알림 버튼. 안 읽은 수 배지가 붙고, 누르면 최근 알림 5건 드롭다운이 열린다. */
export function NotificationBell() {
  const location = useLocation()
  const wrap = useRef<HTMLDivElement>(null)
  const button = useRef<HTMLButtonElement>(null)
  const menu = useRef<HTMLDivElement>(null)
  const [open, setOpen] = useState(false)
  // 화면을 옮기면 닫는다. 렌더 중 상태 조정 방식이다(AppShell의 서랍과 같다).
  const [seenKey, setSeenKey] = useState(location.key)
  if (seenKey !== location.key) {
    setSeenKey(location.key)
    setOpen(false)
  }
  const recent = useRecentNotifications(open)

  useEffect(() => {
    if (!open) return
    // 열면 포커스를 드롭다운 안으로 옮겨 키보드로 바로 항목에 닿게 하고, Esc로 닫으면 버튼으로 돌려준다
    menu.current?.focus()
    const onKeyDown = (event: KeyboardEvent) => {
      if (event.key !== 'Escape') return
      setOpen(false)
      button.current?.focus()
    }
    const onPointerDown = (event: MouseEvent) => {
      if (!wrap.current?.contains(event.target as Node)) setOpen(false)
    }
    document.addEventListener('keydown', onKeyDown)
    document.addEventListener('mousedown', onPointerDown)
    return () => {
      document.removeEventListener('keydown', onKeyDown)
      document.removeEventListener('mousedown', onPointerDown)
    }
  }, [open])

  return (
    <div ref={wrap} className="bell-wrap">
      <button ref={button} type="button" className="button button--quiet shell__bell" aria-expanded={open} aria-haspopup="dialog" aria-controls={open ? 'recent-notifications' : undefined} onClick={() => setOpen(!open)}>
        <BellIcon />
        <span className="visually-hidden">알림</span>
        <UnreadBadge />
      </button>
      {open && (
        <div ref={menu} tabIndex={-1} id="recent-notifications" role="dialog" aria-label="최근 알림" className="bell-menu">
          <QueryState query={recent}>
            {(items) =>
              items.length === 0 ? (
                <p className="empty-note bell-menu__empty">새 알림이 없어요</p>
              ) : (
                <ul className="notification-list">
                  {items.map((item) => (
                    <NotificationItem key={item.id} notification={item} />
                  ))}
                </ul>
              )
            }
          </QueryState>
          <Link to="/notifications" className="bell-menu__all">
            알림 모두 보기
          </Link>
        </div>
      )}
    </div>
  )
}

function BellIcon() {
  return (
    <svg width="20" height="20" viewBox="0 0 24 24" aria-hidden="true" fill="none" stroke="currentColor" strokeWidth="1.8" strokeLinecap="round" strokeLinejoin="round">
      <path d="M6 16V11a6 6 0 1 1 12 0v5l1.5 2h-15z" />
      <path d="M10 20.5a2 2 0 0 0 4 0" />
    </svg>
  )
}
