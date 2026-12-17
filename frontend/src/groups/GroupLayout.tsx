import { useParams, NavLink, Link, Outlet } from 'react-router'
import { ApiError } from '../api/client'
import { useMe } from '../app/auth'
import { ErrorState } from '../components/QueryState'
import { Skeleton } from '../components/Notices'
import { useGroup } from './api'
import type { GroupContext } from './groupContext'
import './groups.css'

/** 그룹 화면 공통 틀: 그룹을 불러와 제목·내 역할·메뉴를 보이고, 볼 수 없으면 안내 화면으로 바꾼다. */
export function GroupLayout() {
  const { groupId = '' } = useParams()
  // 주소의 groupId가 숫자가 아니면 API 경로에 넣지 않는다(예: ..%2F 같은 경로 조작)
  const validId = /^\d+$/.test(groupId)
  const group = useGroup(validId ? groupId : '')
  const me = useMe()

  if (!validId) return <NoAccess />
  if (group.isPending || me.isPending) return <Skeleton label="그룹을 불러오는 중" />
  if (group.isError) {
    const status = group.error instanceof ApiError ? group.error.status : 0
    if (status === 403 || status === 404) return <NoAccess />
    return <ErrorState error={group.error} onRetry={() => void group.refetch()} />
  }
  if (me.isError) return <ErrorState error={me.error} onRetry={() => void me.refetch()} />

  const isOwner = me.data.id !== undefined && group.data.owner?.id === me.data.id
  const context: GroupContext = { groupId, group: group.data, isOwner, myId: me.data.id }
  return (
    <section>
      <header className="group-head">
        <h1 className="page-title">{group.data.name}</h1>
        <p className="group-head__meta">
          <span className={isOwner ? 'badge group-role group-role--owner' : 'badge group-role'}>내 역할: {isOwner ? 'OWNER' : '멤버'}</span>
        </p>
      </header>
      <nav className="group-tabs" aria-label="그룹 메뉴">
        <NavLink to={`/groups/${groupId}`} end>
          개요
        </NavLink>
        <NavLink to={`/groups/${groupId}/members`}>멤버</NavLink>
        {isOwner && <NavLink to={`/groups/${groupId}/spaces`}>스페이스</NavLink>}
        {isOwner && <NavLink to={`/groups/${groupId}/invitations`}>초대</NavLink>}
        {isOwner && <NavLink to={`/groups/${groupId}/settings`}>설정</NavLink>}
      </nav>
      <Outlet key={groupId} context={context} />
    </section>
  )
}

function NoAccess() {
  return (
    <section className="sheet group-noaccess">
      <h1 className="sheet__title">이 그룹을 볼 수 없어요</h1>
      <p>그룹이 없어졌거나 멤버가 아니에요. 초대를 받았다면 받은 초대에서 수락해 주세요.</p>
      <Link to="/groups" className="button button--primary">
        그룹 목록으로
      </Link>
    </section>
  )
}
