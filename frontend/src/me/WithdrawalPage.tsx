import { useState } from 'react'
import { api } from '../api/client'
import { useEndSession } from '../app/session'
import { useMe } from '../app/auth'
import { ErrorState } from '../components/QueryState'
import { Skeleton } from '../components/Notices'
import { ReauthModal, type Reauth } from '../components/ReauthModal'
import { MeTabs } from './MeTabs'

/** 탈퇴. 본인 재확인 뒤 호출하며, OWNER인 그룹이나 담당 스페이스가 있으면 막힌다(정책 7.5, 7.8). */
export function WithdrawalPage() {
  const me = useMe()
  const endSession = useEndSession()
  const [open, setOpen] = useState(false)

  async function withdraw(reauth: Reauth) {
    await api.post('/users/me/withdrawal', reauth)
    await endSession('탈퇴했어요. 그동안 이용해 주셔서 감사합니다.')
  }

  return (
    <section>
      <h1 className="page-title">탈퇴</h1>
      <MeTabs />
      {me.isPending ? (
        <Skeleton label="내 정보를 불러오는 중" />
      ) : me.isError ? (
        <ErrorState error={me.error} onRetry={() => void me.refetch()} />
      ) : (
        me.data.role === 'OPERATOR' ? (
          <p className="notice">운영자 계정은 탈퇴할 수 없어요.</p>
        ) : (
        <div className="form me-section">
          <p>탈퇴하면 이 계정으로 더는 로그인할 수 없어요. 작성한 기록에는 탈퇴한 사용자로 표시돼요.</p>
          <ul>
            <li>OWNER인 그룹이 있으면 먼저 다른 멤버에게 양도해야 해요.</li>
            <li>담당 중인 스페이스가 있으면 담당을 넘기거나 인계를 마쳐야 해요.</li>
            <li>진행 중인 인계의 인계자·인수자라면 그 인계가 끝나거나 취소된 뒤에 탈퇴할 수 있어요.</li>
          </ul>
          <div className="form__actions">
            <button type="button" className="button button--danger" onClick={() => setOpen(true)}>
              탈퇴하기
            </button>
          </div>
          {open && (
            <ReauthModal
              description="탈퇴하려면 본인 확인이 필요해요. 이 작업은 되돌릴 수 없어요."
              confirmLabel="탈퇴 확정"
              withCode={me.data.twoFactorEnabled ?? false}
              onSubmit={withdraw}
              onClose={() => setOpen(false)}
            />
          )}
        </div>
        )
      )}
    </section>
  )
}
