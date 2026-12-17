import { useState, type FormEvent } from 'react'
import { Field } from '../components/Field'
import { FormAlert } from '../components/Notices'
import { LoadingState, ErrorState } from '../components/QueryState'
import { useGroupContext } from '../groups/groupContext'
import { errorText, fieldErrorsOf, needsAlert } from '../lib/formErrors'
import { formatKst } from '../lib/format'
import { useCancelInvitation, useInvite, useSentInvitations } from './api'

/** 보낸 초대: 대기 목록, 초대하기, 취소. OWNER만 쓴다(정책 2.4). */
export function GroupInvitationsPage() {
  const { groupId, isOwner } = useGroupContext()
  const [email, setEmail] = useState('')
  const invitations = useSentInvitations(groupId, isOwner)
  const invite = useInvite(groupId)
  const cancel = useCancelInvitation(groupId)

  if (!isOwner) return <p className="notice">초대는 OWNER만 보낼 수 있어요.</p>

  function submit(event: FormEvent) {
    event.preventDefault()
    cancel.reset()
    invite.mutate(email.trim(), { onSuccess: () => setEmail('') })
  }

  return (
    <div className="group-body">
      <form className="sheet form" onSubmit={submit} noValidate>
        <h2 className="sheet__title">초대하기</h2>
        {needsAlert(invite.error, ['email']) && <FormAlert>{errorText(invite.error)}</FormAlert>}
        <Field
          label="초대할 이메일"
          type="email"
          autoComplete="off"
          hint="아직 가입하지 않은 이메일도 초대할 수 있어요. 초대는 7일 동안 유효하고, 같은 이메일을 다시 초대하면 이전 초대는 무효가 돼요."
          value={email}
          error={fieldErrorsOf(invite.error).email}
          onChange={(event) => setEmail(event.target.value)}
        />
        <div className="form__actions">
          <button type="submit" className="button button--primary" disabled={invite.isPending}>
            초대하기
          </button>
        </div>
      </form>
      <section className="sheet" aria-labelledby="sent-invitations">
        <h2 id="sent-invitations" className="sheet__title">
          보낸 초대
        </h2>
        {cancel.isError && <FormAlert>{errorText(cancel.error)}</FormAlert>}
        {invitations.isPending ? (
          <LoadingState label="초대를 불러오는 중" />
        ) : invitations.isError ? (
          <ErrorState error={invitations.error} onRetry={() => void invitations.refetch()} />
        ) : invitations.data.length === 0 ? (
          <p className="group-note">대기 중인 초대가 없어요</p>
        ) : (
          <ul className="row-list" aria-label="대기 중인 초대">
            {invitations.data.map((item) => (
              <li key={item.id} className="row-list__item">
                <div>
                  <span className="row-list__main">{item.email}</span>
                  {item.expiresAt && <span className="row-list__sub">{formatKst(item.expiresAt)}까지</span>}
                </div>
                <button
                  type="button"
                  className="button button--quiet"
                  aria-label={`${item.email} 초대 취소`}
                  disabled={cancel.isPending}
                  onClick={() => cancel.mutate(item.id ?? 0)}
                >
                  취소
                </button>
              </li>
            ))}
          </ul>
        )}
      </section>
    </div>
  )
}
