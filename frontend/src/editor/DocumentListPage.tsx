import { Link } from 'react-router'
import { QueryState } from '../components/QueryState'
import { displayName, formatKstDate } from '../lib/format'
import { useSpaceContext } from '../spaces/spaceContext'
import { useDocumentList } from './api'
import './editor.css'

/** 스페이스의 인수인계서 목록: 작성 중 문서와 고정된 과거 문서(최신순). 열기는 읽기 화면으로 간다. */
export function DocumentListPage() {
  const { spaceId, isAssignee } = useSpaceContext()
  const list = useDocumentList(spaceId)
  const base = `/spaces/${spaceId}`
  return (
    <section className="sheet" aria-labelledby="doc-list-title">
      <h2 id="doc-list-title" className="sheet__title">
        인수인계서
      </h2>
      <QueryState query={list}>
        {(data) => (
          <>
            {data.current && (
              <p>
                <Link to={isAssignee ? `${base}/handover-document` : `${base}/handover-document/view`}>작성 중인 문서</Link> <span>{data.current.title}</span>
              </p>
            )}
            {(data.frozen ?? []).length === 0 ? (
              <p>고정된 문서가 없어요</p>
            ) : (
              <ul className="doc-list">
                {data.frozen?.map((doc) => (
                  <li key={doc.id}>
                    <Link to={`${base}/handover-documents/${doc.id}`}>{doc.title}</Link>{' '}
                    <span>{doc.frozenReason === 'FORCED_REASSIGNMENT' ? '인계 없이 종료' : '인계 완료'}</span>{' '}
                    <span>{doc.frozenAt ? formatKstDate(doc.frozenAt) : ''}</span>{' '}
                    <span>{displayName(doc.author?.name, doc.author?.withdrawn)}</span>
                  </li>
                ))}
              </ul>
            )}
          </>
        )}
      </QueryState>
    </section>
  )
}
