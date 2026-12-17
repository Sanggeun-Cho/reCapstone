import { useState } from 'react'
import { Link, useNavigate } from 'react-router'
import { ConfirmModal } from '../components/ConfirmModal'
import { LoadingState, ErrorState } from '../components/QueryState'
import { useForgetGroup } from '../groups/api'
import { useGroupContext } from '../groups/groupContext'
import { formatKstDate } from '../lib/format'
import { useLeaveGroup, useMembers, useRemoveMember } from './api'
import { OwnerTransferModal } from './OwnerTransferModal'

type Dialog = { kind: 'remove' | 'transfer'; userId: number; name: string } | { kind: 'leave' } | null

/** 멤버 목록. OWNER는 제거·양도, 모두 "그룹 떠나기"를 쓴다. 모바일에서도 쓴다. */
export function MembersPage() {
  const { groupId, isOwner } = useGroupContext()
  const navigate = useNavigate()
  const members = useMembers(groupId)
  const remove = useRemoveMember(groupId)
  const leave = useLeaveGroup(groupId)
  const forget = useForgetGroup(groupId)
  const [dialog, setDialog] = useState<Dialog>(null)
  const close = () => setDialog(null)

  return (
    <section className="sheet" aria-labelledby="members-title">
      <div className="list-head">
        <h2 id="members-title" className="sheet__title">
          멤버
        </h2>
        <div className="list-head__actions">
          {isOwner && (
            <Link to={`/groups/${groupId}/members/history`} className="button button--secondary">
              멤버 이력
            </Link>
          )}
          <button type="button" className="button button--quiet" onClick={() => setDialog({ kind: 'leave' })}>
            그룹 떠나기
          </button>
        </div>
      </div>
      {members.isPending ? (
        <LoadingState label="멤버를 불러오는 중" />
      ) : members.isError ? (
        <ErrorState error={members.error} onRetry={() => void members.refetch()} />
      ) : (
        <div className="table-wrap">
          <table className="table" aria-label="멤버 목록">
            <thead>
              <tr>
                <th scope="col">이름</th>
                <th scope="col">역할</th>
                <th scope="col">이메일</th>
                <th scope="col">업무용 전화번호</th>
                <th scope="col">가입일</th>
                {isOwner && (
                  <th scope="col">
                    <span className="visually-hidden">관리</span>
                  </th>
                )}
              </tr>
            </thead>
            <tbody>
              {members.data.map((member) => (
                <tr key={member.userId}>
                  <td>{member.name}</td>
                  <td>
                    <span className={member.owner ? 'badge group-role group-role--owner' : 'badge group-role'}>{member.owner ? 'OWNER' : '멤버'}</span>
                  </td>
                  <td>{member.email}</td>
                  <td>{member.workPhone || '-'}</td>
                  <td>{member.joinedAt ? formatKstDate(member.joinedAt) : ''}</td>
                  {isOwner && (
                    <td>
                      {!member.owner && (
                        <div className="table__actions">
                          <button
                            type="button"
                            className="button button--quiet"
                            aria-label={`${member.name}에게 양도`}
                            onClick={() => setDialog({ kind: 'transfer', userId: member.userId ?? 0, name: member.name ?? '' })}
                          >
                            양도
                          </button>
                          <button
                            type="button"
                            className="button button--quiet"
                            aria-label={`${member.name} 제거`}
                            onClick={() => setDialog({ kind: 'remove', userId: member.userId ?? 0, name: member.name ?? '' })}
                          >
                            제거
                          </button>
                        </div>
                      )}
                    </td>
                  )}
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
      {dialog?.kind === 'remove' && (
        <ConfirmModal
          title="멤버 제거"
          description={`${dialog.name}님을 그룹에서 제거할까요? 담당 중인 스페이스가 있으면 제거할 수 없어요.`}
          confirmLabel="제거하기"
          onConfirm={async () => {
            await remove.mutateAsync(dialog.userId)
            close()
          }}
          onClose={close}
        />
      )}
      {dialog?.kind === 'leave' && (
        <ConfirmModal
          title="그룹 떠나기"
          description="이 그룹을 떠날까요? 다시 들어오려면 OWNER의 초대를 받아야 해요. OWNER는 먼저 다른 멤버에게 양도해야 해요."
          confirmLabel="떠나기"
          onConfirm={async () => {
            await leave.mutateAsync()
            await navigate('/groups')
            await forget()
          }}
          onClose={close}
        />
      )}
      {dialog?.kind === 'transfer' && <OwnerTransferModal groupId={groupId} target={dialog} onClose={close} />}
    </section>
  )
}
