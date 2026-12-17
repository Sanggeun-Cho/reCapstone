import { useNavigate } from 'react-router'

/** 로그아웃·탈퇴처럼 세션이 끝난 뒤: 로그인 화면으로 보낸다. */
export function useEndSession() {
  const navigate = useNavigate()
  // 서버 데이터 캐시는 로그인 화면이 열릴 때 비운다(LoginPage). 보호 화면이 아직 떠 있을 때 비우면 다시 불러오기 때문이다
  return async (notice?: string) => {
    await navigate('/login', { replace: true, state: notice ? { notice } : null })
  }
}
