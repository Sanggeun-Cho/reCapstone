import { useState } from 'react'
import { Link, useParams } from 'react-router'
import { ApiError } from '../../api/client'
import { messageOf } from '../../api/errorMessages'
import { useMe } from '../../app/auth'
import { FormAlert, Skeleton } from '../../components/Notices'
import { ErrorState } from '../../components/QueryState'
import { HANDOVER_STATUS_LABEL } from '../../dashboard/labels'
import { snapshotModules } from '../../document/api'
import { DocumentModal } from '../../document/view/DocumentModal'
import { displayName, formatKst } from '../../lib/format'
import { useSpace } from '../../spaces/api'
import { isEnded, useHandover, type HandoverDetail } from '../api'
import { CANCEL_LABEL, STEPS, STEP_LABEL, TURN_STEP } from '../labels'
import { RejectModal } from './RejectModal'
import { SignModal } from './SignModal'

/** 인계 상세: 진행 단계, 서명 현황, 서명·거부, 취소 정보, 문서 보기(정책 5.3~5.6). */
export function HandoverDetailPage() {
  const { handoverId = '' } = useParams()
  const valid = /^\d+$/.test(handoverId)
  const query = useHandover(valid ? handoverId : '0')
  const me = useMe()
  const [dialog, setDialog] = useState<'sign' | 'reject' | 'document' | null>(null)
  const [notice, setNotice] = useState<string | null>(null)
  const [ended, setEnded] = useState(false)

  const error = query.error
  if (!valid || (error instanceof ApiError && (error.status === 403 || error.status === 404))) return <NoAccess />
  if (query.isError) return <ErrorState error={error} onRetry={() => void query.refetch()} />
  if (me.isError) return <ErrorState error={me.error} onRetry={() => void me.refetch()} />
  if (query.isPending || me.isPending) return <Skeleton label="인계를 불러오는 중" />

  const detail = query.data
  const turn = detail.status ? TURN_STEP[detail.status] : undefined
  const mySignature = turn !== undefined && detail.currentSigner?.id === me.data.id && !ended

  function stale(caught: unknown) {
    setDialog(null)
    setNotice(messageOf(caught))
    if (isEnded(caught)) setEnded(true)
  }

  return (
    <section className="sheet" aria-labelledby="handover-title">
      <h1 id="handover-title" className="page-title">
        인계 상세
      </h1>
      <p>{detail.status ? HANDOVER_STATUS_LABEL[detail.status] : ''}</p>
      {notice && <FormAlert>{notice}</FormAlert>}
      <Progress detail={detail} />
      {turn !== undefined && detail.expiresAt && <Expiry expiresAt={detail.expiresAt} />}
      <Signatures detail={detail} />
      {detail.status === 'CANCELED' && <Cancellation cancellation={detail.cancellation ?? {}} />}
      <div className="form__actions">
        {mySignature && !ended && (
          <>
            <button type="button" className="button button--primary" onClick={() => setDialog('sign')}>
              서명하기
            </button>
            <button type="button" className="button button--danger" onClick={() => setDialog('reject')}>
              거부하기
            </button>
          </>
        )}
        {detail.snapshot && (
          <button type="button" className="button button--secondary" onClick={() => setDialog('document')}>
            문서 보기
          </button>
        )}
      </div>
      {dialog === 'sign' && <SignModal handoverId={handoverId} withCode={me.data.twoFactorEnabled === true} onClose={() => setDialog(null)} onStale={stale} />}
      {dialog === 'reject' && <RejectModal handoverId={handoverId} onClose={() => setDialog(null)} onStale={stale} />}
      {dialog === 'document' && <SnapshotModal detail={detail} onClose={() => setDialog(null)} />}
    </section>
  )
}

function NoAccess() {
  return (
    <section className="sheet group-noaccess">
      <h1 className="sheet__title">이 인계를 볼 수 없어요</h1>
      <Link to="/" className="button button--primary">
        대시보드로
      </Link>
    </section>
  )
}

function Progress({ detail }: { detail: HandoverDetail }) {
  const current = detail.status ? TURN_STEP[detail.status] : undefined
  const signed = new Set((detail.signatures ?? []).map((signature) => signature.step))
  return (
    <ol className="steps" aria-label="진행 단계">
      {STEPS.map((step) => (
        <li key={step} aria-current={step === current ? 'step' : undefined}>
          {STEP_LABEL[step]}
          {signed.has(step) && ' ✓'}
        </li>
      ))}
    </ol>
  )
}

function Expiry({ expiresAt }: { expiresAt: string }) {
  const [now] = useState(() => Date.now())
  const left = Date.parse(expiresAt) - now
  const days = Math.max(0, Math.floor(left / 86_400_000))
  const hours = Math.max(0, Math.floor((left % 86_400_000) / 3_600_000))
  return (
    <dl className="group-facts">
      <div>
        <dt>만료 시각</dt>
        <dd>{formatKst(expiresAt)}</dd>
      </div>
      <div>
        <dt>남은 시간</dt>
        <dd>{left <= 0 ? '만료됨' : `${days}일 ${hours}시간`}</dd>
      </div>
    </dl>
  )
}

function Signatures({ detail }: { detail: HandoverDetail }) {
  const bySteps = new Map((detail.signatures ?? []).map((signature) => [signature.step, signature]))
  return (
    <div className="table-wrap">
      <table className="table" aria-label="서명 현황">
        <thead>
          <tr>
            <th scope="col">단계</th>
            <th scope="col">서명자</th>
            <th scope="col">서명 시각</th>
          </tr>
        </thead>
        <tbody>
          {STEPS.map((step) => {
            const signature = bySteps.get(step)
            // 서명하지 않은 단계는 지금 차례여도 아직 대기다. 아직 서명이 없는 취소 인계는 비워 둔다
            if (!signature && detail.status === 'CANCELED') return null
            return (
              <tr key={step}>
                <td>{STEP_LABEL[step]}</td>
                <td>{signature?.signer ? displayName(signature.signer.name, signature.signer.withdrawn) : '-'}</td>
                <td>{signature?.signedAt ? formatKst(signature.signedAt) : '대기'}</td>
              </tr>
            )
          })}
        </tbody>
      </table>
    </div>
  )
}

function Cancellation({ cancellation }: { cancellation: NonNullable<HandoverDetail['cancellation']> }) {
  return (
    <section aria-label="취소 정보">
      <dl className="group-facts">
        {cancellation.by && (
          <div>
            <dt>거부자</dt>
            <dd>{displayName(cancellation.by.name, cancellation.by.withdrawn)}</dd>
          </div>
        )}
        {cancellation.rejectionReason && (
          <div>
            <dt>사유</dt>
            <dd>{cancellation.rejectionReason}</dd>
          </div>
        )}
        {cancellation.at && (
          <div>
            <dt>시각</dt>
            <dd>{formatKst(cancellation.at)}</dd>
          </div>
        )}
        {cancellation.reason && (
          <div>
            <dt>유형</dt>
            <dd>{CANCEL_LABEL[cancellation.reason]}</dd>
          </div>
        )}
      </dl>
    </section>
  )
}

function SnapshotModal({ detail, onClose }: { detail: HandoverDetail; onClose: () => void }) {
  const snapshot = detail.snapshot
  const space = useSpace(String(detail.spaceId ?? ''))
  return (
    <DocumentModal
      spaceId={String(detail.spaceId ?? '')}
      document={{ title: snapshot?.title ?? '', modules: snapshotModules(snapshot) }}
      cover={{
        group: space.data?.group?.name ?? '',
        space: space.data?.name ?? '',
        assignor: displayName(detail.assignor?.name, detail.assignor?.withdrawn),
        receiver: displayName(detail.receiver?.name, detail.receiver?.withdrawn),
        date: snapshot?.capturedAt ?? '',
        state: detail.status === 'COMPLETED' ? 'HANDOVER_COMPLETED' : detail.status === 'CANCELED' ? 'HANDOVER_CANCELED' : 'FROZEN',
      }}
      signatures={detail.signatures ?? []}
      onClose={onClose}
    />
  )
}
