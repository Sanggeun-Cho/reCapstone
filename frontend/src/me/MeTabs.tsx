import { NavLink } from 'react-router'
import { useMe } from '../app/auth'

/** 내 정보·보안·탈퇴 화면을 오가는 탭. 운영자 계정은 탈퇴할 수 없어 탈퇴 탭이 없다(정책 7.8 제1항). */
export function MeTabs() {
  const { data: me } = useMe()
  return (
    <nav className="me-tabs" aria-label="내 계정">
      <NavLink to="/me" end>
        내 정보
      </NavLink>
      {me?.role !== 'OPERATOR' && <NavLink to="/me/spaces">내 스페이스</NavLink>}
      <NavLink to="/me/security">보안</NavLink>
      {me?.role !== 'OPERATOR' && <NavLink to="/me/withdrawal">탈퇴</NavLink>}
    </nav>
  )
}
