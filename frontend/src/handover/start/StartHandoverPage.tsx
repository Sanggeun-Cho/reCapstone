import { useId, useState, type FormEvent } from 'react'
import { Link, useNavigate } from 'react-router'
import { useMe } from '../../app/auth'
import { ConfirmModal } from '../../components/ConfirmModal'
import { Field } from '../../components/Field'
import { FormAlert } from '../../components/Notices'
import { ErrorState, LoadingState } from '../../components/QueryState'
import { useReadiness } from '../../editor/api'
import { useTrash } from '../../files/api'
import { useMembers } from '../../members/api'
import { useSpaceContext } from '../../spaces/spaceContext'
import { useStartHandover } from '../api'

/** 인계 시작: 시작 조건(휴지통 비움, 시작 전 확인 통과) 체크리스트와 인수자 선택(정책 5.1). */
export function StartHandoverPage() {
  const { spaceId, groupId, isAssignee } = useSpaceContext()
  const me = useMe()
  const trash = useTrash(spaceId, isAssignee)
  const readiness = useReadiness(spaceId)
  const members = useMembers(groupId, isAssignee)

  if (!isAssignee) return <p className="sheet">담당자만 인계를 시작할 수 있어요.</p>
  if (trash.isError) return <ErrorState error={trash.error} onRetry={() => void trash.refetch()} />
  if (readiness.isError) return <ErrorState error={readiness.error} onRetry={() => void readiness.refetch()} />
  if (me.isError) return <ErrorState error={me.error} onRetry={() => void me.refetch()} />
  if (trash.isPending || readiness.isPending || me.isPending) return <LoadingState />

  const trashEmpty = trash.data.length === 0
  const ready = readiness.data.ready === true
  const candidates = (members.data ?? []).filter((member) => member.userId !== me.data.id && member.email)
  return (
    <section className="sheet" aria-labelledby="start-title">
      <h2 id="start-title" className="sheet__title">
        인계 시작
      </h2>
      <ul className="checklist" aria-label="시작 조건">
        <Condition label="휴지통이 비어 있음" met={trashEmpty} to={`/spaces/${spaceId}/trash`} linkLabel="휴지통 열기" />
        <Condition label="시작 전 확인 통과" met={ready} to={`/spaces/${spaceId}/handover-document`} linkLabel="점검하러 가기" />
      </ul>
      <StartForm spaceId={spaceId} met={trashEmpty && ready} myEmail={me.data.email ?? ''} emails={candidates.map((member) => member.email ?? '')} />
    </section>
  )
}

function Condition({ label, met, to, linkLabel }: { label: string; met: boolean; to: string; linkLabel: string }) {
  return (
    <li>
      <span>{label}</span> <strong>{met ? '충족' : '미충족'}</strong>
      {!met && (
        <>
          {' '}
          <Link to={to}>{linkLabel}</Link>
        </>
      )}
    </li>
  )
}

function StartForm({ spaceId, met, myEmail, emails }: { spaceId: string; met: boolean; myEmail: string; emails: string[] }) {
  const navigate = useNavigate()
  const start = useStartHandover(spaceId)
  const listId = useId()
  const [email, setEmail] = useState('')
  const [confirming, setConfirming] = useState(false)
  const [problem, setProblem] = useState<string | null>(null)

  function submit(event: FormEvent) {
    event.preventDefault()
    const value = email.trim()
    if (value === '' || !met) return
    if (value.toLowerCase() === myEmail.toLowerCase()) {
      setProblem('본인에게는 인계할 수 없어요')
      return
    }
    setProblem(null)
    setConfirming(true)
  }

  async function confirm() {
    const detail = await start.mutateAsync(email.trim())
    void navigate(`/handovers/${detail.id}`)
  }

  return (
    <form className="form" onSubmit={submit} noValidate>
      {problem && <FormAlert>{problem}</FormAlert>}
      <Field label="인수자 이메일" type="email" list={listId} value={email} onChange={(event) => setEmail(event.target.value)} />
      <datalist id={listId}>
        {emails.map((value) => (
          <option key={value} value={value} />
        ))}
      </datalist>
      <div className="form__actions">
        <button type="submit" className="button button--primary" disabled={!met || email.trim() === ''}>
          인계 시작
        </button>
      </div>
      {confirming && (
        <ConfirmModal
          title="인계를 시작할까요?"
          description="시작하면 스페이스가 읽기 전용이 돼요"
          confirmLabel="시작"
          onConfirm={confirm}
          onClose={() => setConfirming(false)}
        />
      )}
    </form>
  )
}
