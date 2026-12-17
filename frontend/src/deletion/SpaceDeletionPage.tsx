import { useState, type FormEvent } from 'react'
import { useNavigate } from 'react-router'
import { useMe } from '../app/auth'
import { Field } from '../components/Field'
import { Modal } from '../components/Modal'
import { FormAlert } from '../components/Notices'
import { ReauthModal, type Reauth } from '../components/ReauthModal'
import { ErrorState, LoadingState } from '../components/QueryState'
import { errorText } from '../lib/formErrors'
import { formatKst } from '../lib/format'
import {
  useApproveDeletion,
  useDeletionRequest,
  useForgetSpace,
  useRejectDeletion,
  useRequestDeletion,
  useWithdrawDeletion,
} from '../spaces/api'
import { useSpaceContext } from '../spaces/spaceContext'

type Dialog = 'request' | 'approve' | 'reject' | null

/** 삭제 요청(정책 3.4): OWNER와 담당자 중 한 사람이 요청하고, 요청하지 않은 쪽이 승인·거절한다. 요청자는 철회한다. */
export function SpaceDeletionPage() {
  const { spaceId, groupId, isOwner, isAssignee, locked } = useSpaceContext()
  const me = useMe()
  const navigate = useNavigate()
  const canUse = isOwner || isAssignee
  const pending = useDeletionRequest(spaceId, canUse)
  const request = useRequestDeletion(spaceId)
  const approve = useApproveDeletion(spaceId)
  const withdraw = useWithdrawDeletion(spaceId)
  const forget = useForgetSpace(spaceId)
  const [dialog, setDialog] = useState<Dialog>(null)
  const withCode = me.data?.twoFactorEnabled ?? false

  if (!canUse) return <p className="sheet">담당자와 OWNER만 삭제를 요청할 수 있어요.</p>

  /** 삭제가 끝나면 볼 수 없는 스페이스 화면을 떠나 목록으로 간다. 캐시 정리는 이동한 뒤에 한다. */
  async function leave() {
    await navigate(isOwner ? `/groups/${groupId}/spaces` : '/me/spaces')
    await forget()
  }

  async function requestDeletion(reauth: Reauth) {
    const result = await request.mutateAsync({ reauth })
    setDialog(null)
    if (result.deleted) await leave()
  }

  async function approveDeletion(reauth: Reauth) {
    await approve.mutateAsync({ reauth })
    await leave()
  }

  const requestedBy = pending.data?.requestedBy
  const mine = requestedBy?.id !== undefined && requestedBy.id === me.data?.id

  return (
    <section className="sheet" aria-labelledby="deletion-title">
      <h2 id="deletion-title" className="sheet__title">
        스페이스 삭제
      </h2>
      {pending.isPending ? (
        <LoadingState label="삭제 요청을 불러오는 중" />
      ) : pending.isError ? (
        <ErrorState error={pending.error} onRetry={() => void pending.refetch()} />
      ) : pending.data ? (
        <>
          <p>
            {requestedBy?.name}님이 삭제를 요청했어요.{mine && ' 상대방의 승인을 기다리고 있어요.'}
            {pending.data.expiresAt && ` (만료 ${formatKst(pending.data.expiresAt)})`}
          </p>
          {withdraw.error != null && <FormAlert>{errorText(withdraw.error)}</FormAlert>}
          <div className="form__actions">
            {mine ? (
              <button type="button" className="button button--secondary" disabled={withdraw.isPending} onClick={() => withdraw.mutate()}>
                요청 철회
              </button>
            ) : (
              <>
                <button type="button" className="button button--danger" onClick={() => setDialog('approve')}>
                  승인
                </button>
                <button type="button" className="button button--secondary" onClick={() => setDialog('reject')}>
                  거절
                </button>
              </>
            )}
          </div>
        </>
      ) : (
        <>
          <p>삭제하려면 OWNER와 담당자 양쪽의 동의가 필요해요.</p>
          <button type="button" className="button button--danger" disabled={locked} onClick={() => setDialog('request')}>
            삭제 요청
          </button>
        </>
      )}
      {dialog === 'request' && (
        <ReauthModal title="스페이스 삭제 요청" description="본인 확인 뒤 삭제를 요청해요." confirmLabel="삭제 요청" withCode={withCode} onSubmit={requestDeletion} onClose={() => setDialog(null)} />
      )}
      {dialog === 'approve' && (
        <ReauthModal title="삭제 승인" description="승인하면 스페이스가 삭제돼요." confirmLabel="승인" withCode={withCode} onSubmit={approveDeletion} onClose={() => setDialog(null)} />
      )}
      {dialog === 'reject' && <RejectModal spaceId={spaceId} onClose={() => setDialog(null)} />}
    </section>
  )
}

function RejectModal({ spaceId, onClose }: { spaceId: string; onClose: () => void }) {
  const reject = useRejectDeletion(spaceId)
  const [reason, setReason] = useState('')

  function submit(event: FormEvent) {
    event.preventDefault()
    reject.mutate(reason.trim(), { onSuccess: onClose })
  }

  return (
    <Modal title="삭제 거절" busy={reject.isPending} onClose={onClose}>
      <form className="form" onSubmit={submit} noValidate>
        {reject.error != null && <FormAlert>{errorText(reject.error)}</FormAlert>}
        <Field label="거절 사유 (선택)" maxLength={500} value={reason} onChange={(event) => setReason(event.target.value)} />
        <div className="form__actions">
          <button type="submit" className="button button--danger" disabled={reject.isPending}>
            거절
          </button>
          <button type="button" className="button button--quiet" disabled={reject.isPending} onClick={onClose}>
            취소
          </button>
        </div>
      </form>
    </Modal>
  )
}
