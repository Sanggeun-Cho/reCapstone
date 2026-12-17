import { useId } from 'react'
import { Link } from 'react-router'
import { formatKst } from '../lib/format'
import { useReceivedInvitations } from './api'

/** 받은 초대: 있을 때만 나타나는 안내 카드. 수락·거절은 초대 목록 화면(FE-3)에서 한다. */
export function InvitationsCard() {
  const headingId = useId()
  const { data } = useReceivedInvitations()
  if (!data?.length) return null
  return (
    <section aria-labelledby={headingId} className="sheet dash-card dash-card--wide">
      <div className="dash-card__head">
        <h2 id={headingId} className="sheet__title">
          받은 초대
        </h2>
        <span className="dash-card__meta">{data.length}건</span>
      </div>
      <ul className="dash-list">
        {data.map((invitation) => (
          <li key={invitation.id} className="dash-plain">
            {invitation.groupName} — {invitation.inviterName}님이 초대했어요{invitation.expiresAt ? ` (${formatKst(invitation.expiresAt)}까지)` : ''}
          </li>
        ))}
      </ul>
      <Link to="/invitations" className="button button--primary">
        초대 확인
      </Link>
    </section>
  )
}
