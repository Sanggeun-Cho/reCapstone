import { Link, NavLink, Outlet, useParams } from 'react-router'
import { ApiError } from '../api/client'
import { useMe } from '../app/auth'
import { Skeleton } from '../components/Notices'
import { ErrorState } from '../components/QueryState'
import { useGroup } from '../groups/api'
import '../groups/groups.css'
import { useSpace, useSpaceLocked } from './api'
import type { SpaceContext } from './spaceContext'
import './spaces.css'

/** 스페이스 화면 공통 틀: 스페이스·내 역할·인계 잠금을 불러와 제목·메뉴·잠금 배너를 보인다. */
export function SpaceLayout() {
  const { spaceId = '' } = useParams()
  // 주소의 spaceId가 숫자가 아니면 API 경로에 넣지 않는다
  const validId = /^\d+$/.test(spaceId)
  const space = useSpace(validId ? spaceId : '')
  const groupId = space.data?.group?.id
  const group = useGroup(groupId === undefined ? '' : String(groupId))
  const me = useMe()
  const locked = useSpaceLocked(validId ? spaceId : '')

  if (!validId) return <NoAccess />
  // 볼 수 없는 이유(없음·권한 없음)는 어느 조회에서 알게 되든 같은 안내로 보인다(정책 4.3)
  for (const error of [space.error, group.error, locked.error]) {
    if (error instanceof ApiError && (error.status === 403 || error.status === 404)) return <NoAccess />
  }
  if (space.isError) return <ErrorState error={space.error} onRetry={() => void space.refetch()} />
  if (group.isError) return <ErrorState error={group.error} onRetry={() => void group.refetch()} />
  if (me.isError) return <ErrorState error={me.error} onRetry={() => void me.refetch()} />
  if (locked.isError) return <ErrorState error={locked.error} onRetry={() => void locked.refetch()} />
  if (space.isPending || group.isPending || me.isPending || locked.isPending) return <Skeleton label="스페이스를 불러오는 중" />

  const myId = me.data.id
  const isOwner = myId !== undefined && group.data.owner?.id === myId
  const isAssignee = myId !== undefined && space.data.assignee?.id === myId
  const context: SpaceContext = { spaceId, space: space.data, groupId: String(groupId), isOwner, isAssignee, locked: locked.data }
  const base = `/spaces/${spaceId}`
  return (
    <section>
      <header className="group-head">
        <h1 className="page-title">{space.data.name}</h1>
        <p className="group-head__meta">{space.data.group?.name}</p>
      </header>
      <nav className="group-tabs" aria-label="스페이스 메뉴">
        <NavLink to={base} end>
          홈
        </NavLink>
        <NavLink to={`${base}/files`}>파일</NavLink>
        <NavLink to={`${base}/handover-documents`}>문서</NavLink>
        <NavLink to={`${base}/handovers`}>인계 기록</NavLink>
        {isAssignee && <NavLink to={`${base}/chat`}>챗봇</NavLink>}
        {isAssignee && <NavLink to={`${base}/trash`}>휴지통</NavLink>}
        {(isOwner || isAssignee) && <NavLink to={`${base}/assignee`}>담당자</NavLink>}
        {(isOwner || isAssignee) && <NavLink to={`${base}/deletion`}>삭제</NavLink>}
      </nav>
      {context.locked && (
        <p className="notice" role="status">
          인계 중이라 읽기만 가능해요
        </p>
      )}
      <Outlet key={spaceId} context={context} />
    </section>
  )
}

function NoAccess() {
  return (
    <section className="sheet group-noaccess">
      <h1 className="sheet__title">이 스페이스를 볼 수 없어요</h1>
      <Link to="/me/spaces" className="button button--primary">
        내 스페이스로
      </Link>
    </section>
  )
}
