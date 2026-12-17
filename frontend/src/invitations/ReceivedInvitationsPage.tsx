import { useNavigate } from 'react-router'
import { FormAlert } from '../components/Notices'
import { LoadingState, ErrorState } from '../components/QueryState'
import { errorText } from '../lib/formErrors'
import { formatKst } from '../lib/format'
import { useReceivedInvitations, useRespondInvitation } from './api'

/** 받은 초대: 수락하면 그룹 목록으로, 거절하면 목록에서 사라진다. 모바일에서도 쓴다. */
export function ReceivedInvitationsPage() {
  const navigate = useNavigate()
  const invitations = useReceivedInvitations()
  const accept = useRespondInvitation('accept')
  const decline = useRespondInvitation('decline')
  const busy = accept.isPending || decline.isPending
  const error = accept.error ?? decline.error

  return (
    <section>
      <h1 className="page-title">받은 초대</h1>
      {error != null && <FormAlert>{errorText(error)}</FormAlert>}
      {invitations.isPending ? (
        <LoadingState label="초대를 불러오는 중" />
      ) : invitations.isError ? (
        <ErrorState error={invitations.error} onRetry={() => void invitations.refetch()} />
      ) : invitations.data.length === 0 ? (
        <div className="sheet group-empty">
          <p className="group-empty__title">받은 초대가 없어요</p>
        </div>
      ) : (
        <div className="sheet">
          <ul className="row-list" aria-label="받은 초대">
            {invitations.data.map((item) => (
              <li key={item.id} className="row-list__item">
                <div>
                  <strong className="row-list__main">{item.groupName}</strong>
                  <span className="row-list__sub">
                    {item.inviterName}님이 초대했어요{item.expiresAt ? ` · ${formatKst(item.expiresAt)}까지` : ''}
                  </span>
                </div>
                <div className="row-list__actions">
                  <button
                    type="button"
                    className="button button--primary"
                    aria-label={`${item.groupName} 초대 수락`}
                    disabled={busy}
                    onClick={() => {
                      decline.reset()
                      accept.mutate(item.id ?? 0, { onSuccess: () => void navigate('/groups') })
                    }}
                  >
                    수락
                  </button>
                  <button
                    type="button"
                    className="button button--quiet"
                    aria-label={`${item.groupName} 초대 거절`}
                    disabled={busy}
                    onClick={() => {
                      accept.reset()
                      decline.mutate(item.id ?? 0)
                    }}
                  >
                    거절
                  </button>
                </div>
              </li>
            ))}
          </ul>
        </div>
      )}
    </section>
  )
}
