import { useMutation } from '@tanstack/react-query'
import { useEffect, useRef, useState } from 'react'
import { Link, NavLink, Outlet, useLocation } from 'react-router'
import { ApiError, api } from '../api/client'
import { messageOf } from '../api/errorMessages'
import { Seal } from '../components/Seal'
import { useIsMobile } from '../hooks/useIsMobile'
import { useMe } from './auth'
import { useEndSession } from './session'
import './AppShell.css'

const NAV_ITEMS = [
  { to: '/', label: '대시보드', end: true },
  { to: '/groups', label: '그룹', end: false },
  { to: '/notifications', label: '알림', end: false },
] as const

/** 헤더 + 사이드바 + 본문. 모바일 폭에서는 사이드바를 접고 햄버거 버튼으로 연다. */
export function AppShell() {
  const isMobile = useIsMobile()
  const location = useLocation()
  const menuButton = useRef<HTMLButtonElement>(null)
  const [drawerOpen, setDrawerOpen] = useState(false)
  // 화면을 옮기면(앞으로·뒤로 가기, 같은 메뉴 다시 누르기 포함) 서랍을 닫는다. 렌더 중 상태 조정 방식이다.
  const [seenKey, setSeenKey] = useState(location.key)
  if (seenKey !== location.key) {
    setSeenKey(location.key)
    setDrawerOpen(false)
  }
  const menuOpen = isMobile && drawerOpen
  const showNav = !isMobile || menuOpen

  // 서랍이 열려 있으면 Escape로 닫고 햄버거 버튼으로 포커스를 돌려준다.
  useEffect(() => {
    if (!menuOpen) return
    const onKeyDown = (event: KeyboardEvent) => {
      if (event.key !== 'Escape') return
      setDrawerOpen(false)
      menuButton.current?.focus()
    }
    document.addEventListener('keydown', onKeyDown)
    return () => document.removeEventListener('keydown', onKeyDown)
  }, [menuOpen])

  return (
    <div className="shell">
      <header className="shell__header">
        {isMobile && (
          <button
            ref={menuButton}
            type="button"
            className="button button--quiet shell__menu-button"
            aria-expanded={menuOpen}
            aria-controls={menuOpen ? 'main-nav' : undefined}
            onClick={() => setDrawerOpen(!menuOpen)}
          >
            <MenuIcon open={menuOpen} />
            <span className="visually-hidden">{menuOpen ? '메뉴 닫기' : '메뉴 열기'}</span>
          </button>
        )}
        <Link to="/" className="shell__brand">
          <Seal size="sm" />
          {/* 링크 이름은 도장(role="img")이 이미 "인계점"으로 준다. 글자 로고는 두 번 읽히지 않게 숨긴다 */}
          <span className="shell__brand-name" aria-hidden="true">
            인계점
          </span>
        </Link>
        <div className="shell__header-actions">
          <Link to="/notifications" className="button button--quiet shell__bell">
            <BellIcon />
            <span className="visually-hidden">안 읽은 알림 보기</span>
          </Link>
          <MyMenu />
        </div>
      </header>

      <div className="shell__body">
        {showNav && (
          <nav id="main-nav" className={menuOpen ? 'shell__nav shell__nav--drawer' : 'shell__nav'} aria-label="주 메뉴">
            <ul className="shell__nav-list">
              {NAV_ITEMS.map((item) => (
                <li key={item.to}>
                  <NavLink to={item.to} end={item.end} className="shell__nav-link" onClick={() => setDrawerOpen(false)}>
                    {item.label}
                  </NavLink>
                </li>
              ))}
            </ul>
          </nav>
        )}
        {menuOpen && <div className="shell__backdrop" aria-hidden="true" onClick={() => setDrawerOpen(false)} />}
        <main className="shell__main">
          <Outlet />
        </main>
      </div>
    </div>
  )
}

/** 내 메뉴: 이름을 누르면 내 정보·보안 링크와 로그아웃이 펼쳐진다. */
function MyMenu() {
  const { data: me } = useMe()
  const name = me?.name ?? ''
  const location = useLocation()
  const endSession = useEndSession()
  const wrap = useRef<HTMLDivElement>(null)
  const [open, setOpen] = useState(false)
  const [seenKey, setSeenKey] = useState(location.key)
  if (seenKey !== location.key) {
    setSeenKey(location.key)
    setOpen(false)
  }
  const logout = useMutation({
    mutationFn: () => api.post('/auth/logout'),
    // 이미 세션이 끝난 상태(401)여도 로그인 화면으로 보낸다
    onSuccess: () => void endSession(),
    onError: (error) => {
      if (error instanceof ApiError && error.status === 401) void endSession()
    },
  })

  useEffect(() => {
    if (!open) return
    const onKeyDown = (event: KeyboardEvent) => {
      if (event.key === 'Escape') setOpen(false)
    }
    const onPointerDown = (event: MouseEvent) => {
      if (!wrap.current?.contains(event.target as Node)) setOpen(false)
    }
    document.addEventListener('keydown', onKeyDown)
    document.addEventListener('mousedown', onPointerDown)
    return () => {
      document.removeEventListener('keydown', onKeyDown)
      document.removeEventListener('mousedown', onPointerDown)
    }
  }, [open])

  return (
    <div ref={wrap} className="shell__me-wrap">
      <button type="button" className="button button--quiet shell__me" aria-label={`${name} 내 메뉴`} aria-expanded={open} aria-controls={open ? 'my-menu' : undefined} onClick={() => setOpen(!open)}>
        <span className="shell__avatar" aria-hidden="true">
          {name.slice(0, 1)}
        </span>
        <span className="shell__me-name">{name}</span>
      </button>
      {open && (
        <div id="my-menu" className="shell__my-menu">
          <Link to="/me" className="shell__my-menu-item">
            내 정보
          </Link>
          <Link to="/me/security" className="shell__my-menu-item">
            보안
          </Link>
          <button type="button" className="shell__my-menu-item" disabled={logout.isPending} onClick={() => logout.mutate()}>
            로그아웃
          </button>
          {logout.isError && !(logout.error instanceof ApiError && logout.error.status === 401) && (
            <p className="field__error" role="alert">
              {messageOf(logout.error)}
            </p>
          )}
        </div>
      )}
    </div>
  )
}

function MenuIcon({ open }: { open: boolean }) {
  return (
    <svg width="22" height="22" viewBox="0 0 24 24" aria-hidden="true" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round">
      {open ? <path d="M6 6l12 12M18 6L6 18" /> : <path d="M4 7h16M4 12h16M4 17h10" />}
    </svg>
  )
}

function BellIcon() {
  return (
    <svg width="20" height="20" viewBox="0 0 24 24" aria-hidden="true" fill="none" stroke="currentColor" strokeWidth="1.8" strokeLinecap="round" strokeLinejoin="round">
      <path d="M6 16V11a6 6 0 1 1 12 0v5l1.5 2h-15z" />
      <path d="M10 20.5a2 2 0 0 0 4 0" />
    </svg>
  )
}
