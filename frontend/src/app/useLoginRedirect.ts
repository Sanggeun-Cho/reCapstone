import { useEffect } from 'react'
import { useLocation, useNavigate } from 'react-router'
import { ApiError } from '../api/client'

/** 화면을 보는 중 세션이 끝나(401) API가 거절하면 로그인 화면으로 보낸다. 로그인 뒤에는 원래 경로로 돌아온다. */
export function useLoginRedirect(error: unknown) {
  const navigate = useNavigate()
  const location = useLocation()
  const expired = error instanceof ApiError && error.status === 401
  useEffect(() => {
    if (expired) void navigate('/login', { replace: true, state: { from: location.pathname + location.search } })
  }, [expired, navigate, location.pathname, location.search])
}
