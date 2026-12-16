import { NavLink } from 'react-router'

/** 내 정보·보안·탈퇴 화면을 오가는 탭. */
export function MeTabs() {
  return (
    <nav className="me-tabs" aria-label="내 계정">
      <NavLink to="/me" end>
        내 정보
      </NavLink>
      <NavLink to="/me/security">보안</NavLink>
      <NavLink to="/me/withdrawal">탈퇴</NavLink>
    </nav>
  )
}
