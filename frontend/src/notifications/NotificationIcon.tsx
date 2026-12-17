import type { NotificationKind } from './targets'

const PATHS: Record<NotificationKind, string> = {
  invite: 'M4 6h16v12H4zM4 7l8 6 8-6',
  member: 'M12 12a3.5 3.5 0 1 0 0-7 3.5 3.5 0 0 0 0 7zM5 19c.8-3.2 3.4-5 7-5s6.2 1.8 7 5',
  space: 'M3.5 7.5h6l2 2.5h9v8.5h-17z',
  handover: 'M5 8h11l-3-3M19 16H8l3 3',
  sign: 'M4 18c3-6 5-9 7-9s0 6 2 6 3-3 4-3M4 20.5h16',
  warn: 'M12 4l9 15H3zM12 10v4.5M12 17v.5',
}

/** 알림 유형을 그림으로 구분한다. 뜻은 옆의 라벨이 글자로 전하므로 스크린 리더에는 숨긴다. */
export function NotificationIcon({ kind }: { kind: NotificationKind }) {
  return (
    <svg className={`notification-icon notification-icon--${kind}`} width="20" height="20" viewBox="0 0 24 24" aria-hidden="true" fill="none" stroke="currentColor" strokeWidth="1.8" strokeLinecap="round" strokeLinejoin="round">
      <path d={PATHS[kind]} />
    </svg>
  )
}
