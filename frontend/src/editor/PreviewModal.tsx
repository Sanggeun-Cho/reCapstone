import { Modal } from '../components/Modal'
import { ErrorState, LoadingState } from '../components/QueryState'
import { useCurrentDocument } from '../document/api'
import { DocumentModal } from '../document/view/DocumentModal'
import { displayName } from '../lib/format'
import { useSpace } from '../spaces/api'

/** 저장된 현재 문서를 읽기 화면(FE-6)으로 모달에 띄운다. */
export function PreviewModal({ spaceId, dirty, onClose }: { spaceId: string; dirty: boolean; onClose: () => void }) {
  const doc = useCurrentDocument(spaceId)
  const space = useSpace(spaceId)

  if (doc.isPending || space.isPending || doc.isError || space.isError) {
    return (
      <Modal title="미리보기" onClose={onClose}>
        {doc.isError || space.isError ? <ErrorState error={doc.error ?? space.error} onRetry={() => void Promise.all([doc.refetch(), space.refetch()])} /> : <LoadingState />}
        <button type="button" className="button button--quiet" onClick={onClose}>
          닫기
        </button>
      </Modal>
    )
  }

  const loaded = doc.data
  return (
    <DocumentModal
      spaceId={spaceId}
      document={loaded.document}
      cover={{ group: space.data.group?.name ?? '', space: space.data.name ?? '', assignor: loaded.assignor ?? displayName(space.data.assignee?.name), date: loaded.date, state: loaded.state }}
      {...(dirty ? { notice: '저장하지 않은 변경은 반영되지 않았어요' } : {})}
      onClose={onClose}
    />
  )
}
