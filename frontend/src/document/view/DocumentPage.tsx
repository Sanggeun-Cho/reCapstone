import { Link, useParams } from 'react-router'
import { ApiError } from '../../api/client'
import { Skeleton } from '../../components/Notices'
import { ErrorState } from '../../components/QueryState'
import { displayName } from '../../lib/format'
import { useSpace } from '../../spaces/api'
import { useCurrentDocument, useDocumentById } from '../api'
import { HandoverDocumentView } from './HandoverDocumentView'
import { PrintButton } from './PrintButton'

/** 문서 읽기 경로. current이면 작성 중 문서, 아니면 주소의 문서(고정 문서)를 연다. */
export function DocumentPage({ current = false }: { current?: boolean }) {
  const { spaceId = '', documentId = '' } = useParams()
  const validSpace = /^\d+$/.test(spaceId)
  const validDocument = current || /^\d+$/.test(documentId)
  const space = useSpace(validSpace && validDocument ? spaceId : '')
  const currentDoc = useCurrentDocument(current && validSpace ? spaceId : '')
  const byId = useDocumentById(!current && validSpace && validDocument ? spaceId : '', documentId)
  const doc = current ? currentDoc : byId
  const back = `/spaces/${spaceId}`

  if (!validSpace || !validDocument) return <NoDocument title="볼 수 없는 문서예요" back={back} />
  for (const error of [space.error, doc.error]) {
    if (!(error instanceof ApiError)) continue
    if (error.code === 'HANDOVER_DOCUMENT_NOT_CREATED') return <NoDocument title="작성 중인 문서가 없어요" back={back} />
    // 볼 수 없는 이유(없음·권한 없음)는 같은 안내로 보인다. 인수자는 문서가 있는지도 알 수 없다(정책 9.5)
    if (error.status === 403 || error.status === 404) return <NoDocument title="볼 수 없는 문서예요" back={back} />
  }
  if (space.isError) return <ErrorState error={space.error} onRetry={() => void space.refetch()} />
  if (doc.isError) return <ErrorState error={doc.error} onRetry={() => void doc.refetch()} />
  if (space.isPending || doc.isPending) return <Skeleton label="문서를 불러오는 중" />

  const loaded = doc.data
  const cover = {
    group: space.data.group?.name ?? '',
    space: space.data.name ?? '',
    assignor: loaded.assignor ?? displayName(space.data.assignee?.name),
    date: loaded.date,
    state: loaded.state,
  }
  return (
    <div className="doc-page">
      <div className="doc-toolbar no-print">
        <Link to={back} className="button button--quiet">
          스페이스로
        </Link>
        <PrintButton />
      </div>
      <HandoverDocumentView spaceId={spaceId} document={loaded.document} cover={cover} />
    </div>
  )
}

function NoDocument({ title, back }: { title: string; back: string }) {
  return (
    <section className="state">
      <h1 className="page-title">{title}</h1>
      <Link to={back} className="button button--primary">
        스페이스로
      </Link>
    </section>
  )
}
