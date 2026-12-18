import { Link, Navigate, Outlet } from 'react-router'
import { ApiError } from '../api/client'
import { getErrorMessage } from '../api/errorMessages'
import { useMe } from '../app/auth'
import { FormAlert, Skeleton } from '../components/Notices'
import { ErrorState } from '../components/QueryState'

/**
 * 운영자 화면을 감싼다. 로그인하지 않았으면(401) 운영자 로그인으로 보낸다.
 * 운영자 계정이 아니면 접근 불가를, 2단계 인증을 등록하지 않은 운영자는 등록 안내를 보여 준다(정책 10.1, 10.2).
 */
export function RequireOperator() {
  const me = useMe()
  if (me.isPending) {
    return (
      <main>
        <Skeleton label="내 정보를 불러오는 중" />
      </main>
    )
  }
  if (me.isError) {
    if (me.error instanceof ApiError && me.error.status === 401) return <Navigate to="/admin/login" replace />
    return (
      <main>
        <ErrorState error={me.error} onRetry={() => void me.refetch()} />
      </main>
    )
  }
  if (me.data.role !== 'OPERATOR') {
    return (
      <main className="admin-gate">
        <FormAlert>
          이 화면에 접근할 수 없어요. <Link to="/admin/login">로그인 화면</Link>에서 운영자 계정으로 로그인해 주세요.
        </FormAlert>
      </main>
    )
  }
  if (!me.data.twoFactorEnabled) {
    return (
      <main className="admin-gate">
        <FormAlert>
          {getErrorMessage('OPERATOR_TWO_FACTOR_REQUIRED')} <Link to="/me/security">2단계 인증 등록</Link>
        </FormAlert>
      </main>
    )
  }
  return <Outlet />
}
