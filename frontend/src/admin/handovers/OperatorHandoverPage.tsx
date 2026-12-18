import { useState } from 'react'
import { Link, useParams } from 'react-router'
import { ApiError } from '../../api/client'
import { messageOf } from '../../api/errorMessages'
import type { components } from '../../api/schema'
import { FormAlert } from '../../components/Notices'
import { QueryState } from '../../components/QueryState'
import { displayName, formatKst } from '../../lib/format'
import { useOperatorGet } from '../api'
import { ActionModal, type ActionInput } from '../common/ActionModal'
import { useOperatorAction } from '../common/useOperatorAction'
import { handoverStatusText, ONGOING_STATUSES } from '../labels'

type Detail = components['schemas']['HandoverDetailRes']

/** 인계 상세와 진행 중 인계의 강제 취소(정책 10.6, 10.7 제4항). */
export function OperatorHandoverPage() {
  const { handoverId = '' } = useParams()
  const query = useOperatorGet<Detail>(`/handovers/${handoverId}`)
  return <QueryState query={query}>{(handover) => <HandoverView handover={handover} />}</QueryState>
}

function HandoverView({ handover }: { handover: Detail }) {
  const [open, setOpen] = useState(false)
  // 서버가 이미 끝났다고 답하면 목록 상태가 낡았다는 뜻이라 버튼을 거두고 안내만 둔다
  const [endedMessage, setEndedMessage] = useState<string | null>(null)
  // 화면을 연 시각 기준으로 기한이 지났는지 본다(기한이 지난 인계는 취소할 수 없다)
  const [now] = useState(() => Date.now())
  const run = useOperatorAction()
  const expired = handover.expiresAt ? new Date(handover.expiresAt).getTime() <= now : false
  const cancellable = ONGOING_STATUSES.includes(handover.status ?? '') && !expired && endedMessage === null

  async function submit(input: ActionInput) {
    try {
      await run('post', `/handovers/${handover.id}/cancellation`, input)
    } catch (error) {
      if (error instanceof ApiError && (error.code === 'HANDOVER_ENDED' || error.code === 'HANDOVER_EXPIRED')) {
        setEndedMessage(messageOf(error))
        setOpen(false)
        return
      }
      throw error
    }
    setOpen(false)
  }

  return (
    <>
      <h1 className="page-title">인계 #{handover.id}</h1>
      {endedMessage && <FormAlert>{endedMessage}</FormAlert>}
      <dl className="admin-info" aria-label="인계 정보">
        <dt>상태</dt>
        <dd>{handoverStatusText(handover.status, handover.cancellation?.reason)}</dd>
        <dt>인계자</dt>
        <dd>{displayName(handover.assignor?.name, handover.assignor?.withdrawn)}</dd>
        <dt>인수자</dt>
        <dd>{displayName(handover.receiver?.name, handover.receiver?.withdrawn)}</dd>
        <dt>시작</dt>
        <dd>{handover.startedAt ? formatKst(handover.startedAt) : ''}</dd>
        <dt>기한</dt>
        <dd>{handover.expiresAt ? formatKst(handover.expiresAt) : ''}</dd>
        {handover.endedAt && (
          <>
            <dt>종료</dt>
            <dd>{formatKst(handover.endedAt)}</dd>
          </>
        )}
      </dl>
      <p>
        <Link to={`/admin/spaces/${handover.spaceId}`}>스페이스 보기</Link>
      </p>
      {cancellable && (
        <div className="form__actions">
          <button type="button" className="button button--danger" onClick={() => setOpen(true)}>
            강제 취소
          </button>
        </div>
      )}
      {open && <ActionModal title="인계 강제 취소" confirmLabel="강제 취소" onSubmit={submit} onClose={() => setOpen(false)} />}
    </>
  )
}
