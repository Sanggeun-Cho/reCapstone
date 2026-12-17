import { useState } from 'react'
import { Link } from 'react-router'
import { ApiError } from '../api/client'
import { MobileEditGuard } from '../app/MobileEditGuard'
import { Skeleton } from '../components/Notices'
import { ErrorState } from '../components/QueryState'
import { useModuleTypes } from '../document/api'
import { useSpaceContext } from '../spaces/spaceContext'
import { useEditorDocument } from './api'
import { EditorEntry } from './EditorEntry'
import { EditorForm } from './EditorForm'
import './editor.css'

/** 인수인계서 편집기(`/spaces/:spaceId/handover-document`). 모바일은 안내만 보이고, 편집은 담당자만 한다. */
export function EditorPage() {
  return (
    <MobileEditGuard>
      <EditorGate />
    </MobileEditGuard>
  )
}

function EditorGate() {
  const { spaceId, isAssignee, locked } = useSpaceContext()
  if (!isAssignee) return <Blocked spaceId={spaceId} text="담당자만 편집할 수 있어요" />
  // 인계 중에는 문서를 바꿀 수 없다(정책 9.1, 서버도 HANDOVER_IN_PROGRESS로 거절한다)
  if (locked) return <Blocked spaceId={spaceId} text="인계 중이라 편집할 수 없어요" />
  return <EditorLoader spaceId={spaceId} />
}

function Blocked({ spaceId, text }: { spaceId: string; text: string }) {
  return (
    <section className="sheet">
      <p>{text}</p>
      <Link to={`/spaces/${spaceId}/handover-document/view`} className="button button--secondary">
        문서 읽기
      </Link>
    </section>
  )
}

function EditorLoader({ spaceId }: { spaceId: string }) {
  const doc = useEditorDocument(spaceId)
  const types = useModuleTypes()
  // 서버 내용으로 화면을 다시 만들 때마다 올린다(새로 불러오기, 불러오기·초기화)
  const [epoch, setEpoch] = useState(0)

  if (doc.isError && doc.error instanceof ApiError) {
    if (doc.error.code === 'HANDOVER_DOCUMENT_NOT_CREATED') return <EditorEntry spaceId={spaceId} />
    if (doc.error.status === 403 || doc.error.status === 404) {
      return (
        <section className="sheet">
          <p>이 문서를 편집할 수 없어요</p>
        </section>
      )
    }
  }
  if (doc.isError) return <ErrorState error={doc.error} onRetry={() => void doc.refetch()} />
  if (types.isError) return <ErrorState error={types.error} onRetry={() => void types.refetch()} />
  if (doc.isPending || types.isPending) return <Skeleton label="문서를 불러오는 중" />

  return (
    <EditorForm
      key={epoch}
      spaceId={spaceId}
      doc={doc.data}
      specs={types.data.modules ?? []}
      onReload={({ refetch }) => {
        void (refetch ? doc.refetch() : Promise.resolve()).then(() => setEpoch((value) => value + 1))
      }}
    />
  )
}
