import { useEffect } from 'react'
import { Link, useLocation } from 'react-router'
import { QueryState } from '../../components/QueryState'
import { useIsMobile } from '../../hooks/useIsMobile'
import { formatKstDate } from '../../lib/format'
import type { components } from '../../api/schema'
import { useModuleTypes, type ModuleTypes } from '../api'
import type { DocumentCover, DocumentState, ViewDocument } from '../types'
import { ModuleSection } from './ModuleSection'
import { moduleTitle } from './moduleTitle'
import { SignatureBlock } from './SignatureBlock'
import './document.css'

interface Props {
  spaceId: string
  document: ViewDocument
  cover: DocumentCover
  /** 인계 기록에서 열 때 서명 정보를 넘긴다. 없으면 서명란은 빈칸이다 */
  signatures?: components['schemas']['HandoverSignatureRes'][]
}

const STATE_LABEL: Record<DocumentState, string> = {
  DRAFT: '작성 중',
  FROZEN: '고정',
  ENDED_WITHOUT_HANDOVER: '인계 없이 종료',
  HANDOVER_CANCELED: '인계 취소',
  HANDOVER_COMPLETED: '인계 완료',
}

/**
 * 완성 문서 읽기 화면: 표지, 목차, 번호 붙은 모듈 절, 서명란.
 * 인수자 열람, 모바일 읽기, 인계 기록, 미리보기 모달, 근거 링크 이동이 함께 쓴다.
 */
export function HandoverDocumentView(props: Props) {
  const types = useModuleTypes()
  return <QueryState query={types}>{(data) => <Body {...props} types={data} />}</QueryState>
}

function Body({ spaceId, document, cover, signatures, types }: Props & { types: ModuleTypes }) {
  const isMobile = useIsMobile()
  const location = useLocation()
  const targetId = location.hash.startsWith('#module-') ? location.hash.slice(1) : null

  // 목차 링크나 #module-<id> 주소로 들어오면 그 절로 스크롤한다
  useEffect(() => {
    if (targetId) window.document.getElementById(targetId)?.scrollIntoView?.({ block: 'start' })
  }, [targetId, location.key])

  const specOf = (type: string) => types.modules?.find((spec) => spec.type === type)
  return (
    <article className={isMobile ? 'doc doc--stacked' : 'doc'}>
      <section className="doc-cover" aria-label="표지">
        <h2 className="doc-cover__title">{document.title}</h2>
        <dl className="doc-cover__meta">
          <Meta label="그룹" value={cover.group} />
          <Meta label="스페이스" value={cover.space} />
          <Meta label="인계자" value={cover.assignor} />
          <Meta label="인수자" value={cover.receiver ?? '—'} />
          <Meta label="작성일" value={cover.date ? formatKstDate(cover.date) : '—'} />
          <Meta label="상태" value={STATE_LABEL[cover.state]} />
        </dl>
      </section>

      {document.modules.length === 0 ? (
        <p className="doc-empty">작성된 내용이 없어요</p>
      ) : (
        <>
          <nav className="doc-toc" aria-label="목차">
            <h2 className="doc-heading">목차</h2>
            <ol>
              {document.modules.map((module, index) => (
                <li key={module.id}>
                  <Link to={{ hash: `#module-${module.id}` }}>
                    <span className="doc-toc__number">{index + 1}</span> {moduleTitle(module, specOf(module.type))}
                  </Link>
                </li>
              ))}
            </ol>
          </nav>
          {document.modules.map((module, index) => (
            <ModuleSection
              key={module.id}
              spaceId={spaceId}
              number={index + 1}
              module={module}
              spec={specOf(module.type)}
              target={`module-${module.id}` === targetId}
            />
          ))}
        </>
      )}

      <SignatureBlock signatures={signatures} />
    </article>
  )
}

function Meta({ label, value }: { label: string; value: string }) {
  return (
    <div className="doc-cover__row">
      <dt>{label}</dt>
      <dd>{value}</dd>
    </div>
  )
}
