import { Navigate, Outlet, useLocation } from 'react-router'
import { ApiError } from '../api/client'
import { Skeleton } from '../components/Notices'
import { ErrorState } from '../components/QueryState'
import { useMe } from './auth'

/**
 * 로그인이 필요한 경로를 감싼다.
 * 401이면 /login으로 보내고, 그 밖의 오류(서버 장애 등)는 로그아웃으로 오해하지 않게 오류와 "다시 시도"를 보여 준다.
 */
export function RequireAuth() {
  const me = useMe()
  const location = useLocation()

  if (me.isPending) {
    return (
      <main>
        {/* 내 정보(/users/me)가 로그인 상태 확인을 겸한다. 불러오는 동안 막대로 자리를 잡는다 */}
        <Skeleton label="내 정보를 불러오는 중" />
      </main>
    )
  }
  if (me.isError) {
    if (me.error instanceof ApiError && me.error.status === 401) {
      return <Navigate to="/login" replace state={{ from: location.pathname + location.search }} />
    }
    return (
      <main>
        <ErrorState error={me.error} onRetry={() => void me.refetch()} />
      </main>
    )
  }
  return <Outlet />
}
