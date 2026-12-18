import { useState } from 'react'
import { Link, useParams } from 'react-router'
import type { components } from '../../api/schema'
import { FormStatus } from '../../components/Notices'
import { QueryState } from '../../components/QueryState'
import { formatKst } from '../../lib/format'
import { useOperatorGet } from '../api'
import { ROLE_LABEL } from '../labels'
import { UserActions } from './UserActions'
import { userStatusText } from './userStatus'

type Detail = components['schemas']['OperatorUserDetailRes']

/** 회원 상세와 운영 작업(정지·해제·2단계 인증 초기화). */
export function UserDetailPage() {
  const { userId = '' } = useParams()
  const query = useOperatorGet<Detail>(`/users/${userId}`)
  const [notice, setNotice] = useState<string | null>(null)
  return (
    <QueryState query={query}>
      {(user) => (
        <>
          <h1 className="page-title">{user.name}</h1>
          {notice && <FormStatus>{notice}</FormStatus>}
          <dl className="admin-info" aria-label="회원 정보">
            <dt>이메일</dt>
            <dd>{user.email}</dd>
            <dt>연락처</dt>
            <dd>{user.workPhone ?? '-'}</dd>
            <dt>역할</dt>
            <dd>{user.role ? ROLE_LABEL[user.role] : ''}</dd>
            <dt>상태</dt>
            <dd>{userStatusText(user)}</dd>
            <dt>2단계 인증</dt>
            <dd>{user.twoFactorEnabled ? '켬' : '끔'}</dd>
            <dt>가입</dt>
            <dd>{user.createdAt ? formatKst(user.createdAt) : ''}</dd>
            {user.suspendedAt && (
              <>
                <dt>정지 시각</dt>
                <dd>{formatKst(user.suspendedAt)}</dd>
              </>
            )}
            {user.withdrawnAt && (
              <>
                <dt>탈퇴 시각</dt>
                <dd>{formatKst(user.withdrawnAt)}</dd>
              </>
            )}
          </dl>
          {!user.withdrawnAt && <UserActions user={user} onDone={setNotice} />}
          <h2 className="admin-section">소속 그룹</h2>
          {(user.groups ?? []).length === 0 ? (
            <p className="admin-empty">소속 그룹이 없어요</p>
          ) : (
            <ul className="admin-list">
              {user.groups?.map((group) => (
                <li key={group.id}>
                  <Link to={`/admin/groups/${group.id}`}>{group.name}</Link>
                  {group.owner && ' · OWNER'}
                  {group.archived && ' · 보관'}
                </li>
              ))}
            </ul>
          )}
          <h2 className="admin-section">맡은 스페이스</h2>
          {(user.assignedSpaces ?? []).length === 0 ? (
            <p className="admin-empty">맡은 스페이스가 없어요</p>
          ) : (
            <ul className="admin-list">
              {user.assignedSpaces?.map((space) => (
                <li key={space.id}>
                  <Link to={`/admin/spaces/${space.id}`}>{space.name}</Link>
                  {space.archived && ' · 보관'}
                </li>
              ))}
            </ul>
          )}
        </>
      )}
    </QueryState>
  )
}
