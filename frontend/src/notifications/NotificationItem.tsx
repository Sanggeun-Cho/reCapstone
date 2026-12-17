import { useNavigate } from 'react-router'
import { messageOf } from '../api/errorMessages'
import { formatKst } from '../lib/format'
import { isNotificationGone, useMarkRead, type NotificationRes } from './api'
import { NotificationIcon } from './NotificationIcon'
import { pathOfTarget, TYPE_INFO } from './targets'

/**
 * 알림 한 건. 누르면 안 읽은 알림은 읽음 처리한 뒤 대상 화면으로 이동한다.
 * 읽음 호출이 실패하면 이동하지 않는다. 이미 없는 알림(404)이면 오류 없이 목록만 새로 불러온다.
 * `quickRead`는 이동 없이 읽음으로만 표시하는 보조 버튼이다(목록 화면).
 */
export function NotificationItem({ notification, quickRead = false }: { notification: NotificationRes; quickRead?: boolean }) {
  const navigate = useNavigate()
  const markRead = useMarkRead()
  const { id, type, message = '', read = false, target, createdAt } = notification
  const info = type ? TYPE_INFO[type] : undefined
  const path = pathOfTarget(target)

  async function open() {
    if (!read && id !== undefined) {
      try {
        await markRead.mutateAsync(id)
      } catch {
        // 오류는 markRead.error로 보여 준다. 읽음 처리가 안 됐으면 이동하지 않는다
        return
      }
    }
    if (path) await navigate(path)
  }

  const failed = markRead.isError && !isNotificationGone(markRead.error)

  return (
    <li className="notification" data-read={read} data-type={type}>
      <button type="button" className="notification__main" disabled={markRead.isPending} onClick={() => void open()}>
        <NotificationIcon kind={info?.kind ?? 'space'} />
        <span className="notification__body">
          <span className="notification__label">
            {info?.label}
            {!read && <span className="notification__dot" aria-hidden="true" />}
            {!read && <span className="visually-hidden">안 읽음</span>}
          </span>
          <span className="notification__message">{message}</span>
          {createdAt && <span className="notification__time">{formatKst(createdAt)}</span>}
        </span>
      </button>
      {quickRead && !read && id !== undefined && (
        <button type="button" className="button button--quiet notification__quick" disabled={markRead.isPending} onClick={() => markRead.mutate(id)}>
          읽음으로 표시
        </button>
      )}
      {failed && (
        <p className="field__error notification__error" role="alert">
          {messageOf(markRead.error)}
        </p>
      )}
    </li>
  )
}
