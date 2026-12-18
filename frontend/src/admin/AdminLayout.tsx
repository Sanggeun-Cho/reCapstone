import { useMutation } from '@tanstack/react-query'
import { NavLink, Outlet, useNavigate } from 'react-router'
import { ApiError, api } from '../api/client'
import { messageOf } from '../api/errorMessages'
import { useIsMobile } from '../hooks/useIsMobile'
import './admin.css'

const MENU = [
  ['/admin', '통계'],
  ['/admin/users', '회원'],
  ['/admin/groups', '그룹'],
  ['/admin/handovers', '인계'],
  ['/admin/logs', '운영 기록'],
  ['/admin/operators', '운영자 추가'],
] as const

/** 운영자 화면 틀: 좌측 메뉴 + 본문. PC 전용이라 모바일 폭에서는 안내만 보인다. */
export function AdminLayout() {
  const isMobile = useIsMobile()
  const navigate = useNavigate()
  const logout = useMutation({
    mutationFn: () => api.post('/auth/logout'),
    // 이미 세션이 끝난 상태(401)여도 로그인 화면으로 보낸다
    onSuccess: () => void navigate('/admin/login', { replace: true }),
    onError: (error) => {
      if (error instanceof ApiError && error.status === 401) void navigate('/admin/login', { replace: true })
    },
  })

  if (isMobile) {
    return (
      <main className="admin-mobile">
        <p>PC에서 이용해 주세요</p>
      </main>
    )
  }
  return (
    <div className="admin">
      <aside className="admin__side">
        <p className="admin__brand">인계점 운영</p>
        <nav aria-label="운영 메뉴">
          {MENU.map(([to, label]) => (
            <NavLink key={to} to={to} end={to === '/admin'} className="admin__link">
              {label}
            </NavLink>
          ))}
        </nav>
        <button type="button" className="button button--quiet" disabled={logout.isPending} onClick={() => logout.mutate()}>
          로그아웃
        </button>
        {logout.isError && !(logout.error instanceof ApiError && logout.error.status === 401) && (
          <p className="field__error" role="alert">
            {messageOf(logout.error)}
          </p>
        )}
      </aside>
      <main className="admin__main">
        <Outlet />
      </main>
    </div>
  )
}
