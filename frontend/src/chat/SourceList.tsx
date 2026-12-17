import { Link } from 'react-router'
import { messageOf } from '../api/errorMessages'
import { useOpenFile } from '../files/api'
import type { ChatSource } from './api'

interface Props {
  spaceId: string
  sources: ChatSource[] | undefined
}

/** 답변 아래 근거 목록. 문서는 읽기 화면의 해당 모듈로, 파일은 열람 주소로 연다. 근거가 없으면 그리지 않는다. */
export function SourceList({ spaceId, sources }: Props) {
  const open = useOpenFile(spaceId)
  if (!sources || sources.length === 0) return null
  return (
    <div className="chat-sources">
      <span className="chat-sources__label">근거</span>
      <ul aria-label="근거 목록">
        {sources.map((source, index) => (
          <li key={index}>
            {source.type === 'DOCUMENT' ? (
              <DocumentSource spaceId={spaceId} source={source} />
            ) : (
              <>
                <button
                  type="button"
                  className="link-button"
                  disabled={open.isPending || source.itemId === undefined}
                  onClick={() => source.itemId !== undefined && open.mutate({ itemId: source.itemId, inline: true })}
                >
                  {source.name}
                </button>
                <span className="chat-sources__meta">{source.path}</span>
                {source.page !== undefined && <span className="chat-sources__meta">{source.page}쪽</span>}
              </>
            )}
          </li>
        ))}
      </ul>
      {open.isError && (
        <p className="field__error" role="alert">
          {messageOf(open.error)}
        </p>
      )}
    </div>
  )
}

function DocumentSource({ spaceId, source }: { spaceId: string; source: ChatSource }) {
  const draft = source.state === 'DRAFT'
  const pathname = draft ? `/spaces/${spaceId}/handover-document/view` : `/spaces/${spaceId}/handover-documents/${source.documentId}`
  return (
    <>
      <Link to={{ pathname, hash: `#module-${source.moduleId}` }}>
        <span>인수인계서 · {source.moduleTitle}</span>
      </Link>
      <span className="chat-sources__meta">{draft ? '작성 중' : '고정'}</span>
    </>
  )
}
