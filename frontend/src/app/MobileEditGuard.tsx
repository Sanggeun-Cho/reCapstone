import { useId, type ReactNode } from 'react'
import { Link } from 'react-router'
import { useIsMobile } from '../hooks/useIsMobile'
import './MobileEditGuard.css'

/**
 * 작성·편집 화면을 감싼다. 모바일 폭이면 편집 화면 대신 안내를 보여 준다.
 * 모바일은 읽기·서명·담당자 관리·챗봇·알림만 지원한다(docs/intent/프론트-화면-구조.md).
 */
export function MobileEditGuard({ children }: { children: ReactNode }) {
  const isMobile = useIsMobile()
  const titleId = useId()
  if (!isMobile) return <>{children}</>
  return (
    <section className="edit-guard sheet" aria-labelledby={titleId}>
      <h1 id={titleId} className="edit-guard__title">
        PC에서 편집할 수 있어요
      </h1>
      <p className="edit-guard__body">작성과 편집은 넓은 화면에서 해 주세요. 휴대폰에서는 문서를 읽고 서명할 수 있습니다.</p>
      <Link to="/" className="button button--primary">
        대시보드로
      </Link>
    </section>
  )
}
