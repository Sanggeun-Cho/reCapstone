import { useState } from 'react'
import { ConfirmModal } from '../components/ConfirmModal'
import { useIsMobile } from '../hooks/useIsMobile'
import { FormAlert, FormStatus } from '../components/Notices'
import { ErrorState, LoadingState } from '../components/QueryState'
import { useEmptyTrash, usePurgeItem, useRestoreItem, useTrash, type TrashItem } from '../files/api'
import { errorText } from '../lib/formErrors'
import { formatKstDate } from '../lib/format'
import { useSpaceContext } from '../spaces/spaceContext'

type Dialog = { kind: 'purge'; item: TrashItem } | { kind: 'empty' } | null

/** 휴지통(정책 8.5): 담당자만 쓴다. 복구, 영구 삭제, 비우기. */
export function TrashPage() {
  const { spaceId, isAssignee, locked } = useSpaceContext()
  const trash = useTrash(spaceId, isAssignee && !locked)
  const restore = useRestoreItem(spaceId)
  const purge = usePurgeItem(spaceId)
  const empty = useEmptyTrash(spaceId)
  const isMobile = useIsMobile()
  const [dialog, setDialog] = useState<Dialog>(null)
  const [restored, setRestored] = useState<string | null>(null)
  const close = () => setDialog(null)

  if (!isAssignee) return <p className="sheet">휴지통은 담당자만 볼 수 있어요</p>
  if (locked) return <p className="sheet">인계 중에는 휴지통을 쓸 수 없어요</p>

  const items = trash.data ?? []
  return (
    <section className="sheet" aria-labelledby="trash-title">
      <div className="list-head">
        <h2 id="trash-title" className="sheet__title">
          휴지통
        </h2>
        {isMobile ? (
          <p>PC에서 편집할 수 있어요</p>
        ) : (
          <button type="button" className="button button--danger" disabled={items.length === 0} onClick={() => setDialog({ kind: 'empty' })}>
            휴지통 비우기
          </button>
        )}
      </div>
      {restore.error != null && <FormAlert>{errorText(restore.error)}</FormAlert>}
      {restored != null && <FormStatus>복구했어요: {restored}</FormStatus>}
      {trash.isPending ? (
        <LoadingState label="휴지통을 불러오는 중" />
      ) : trash.isError ? (
        <ErrorState error={trash.error} onRetry={() => void trash.refetch()} />
      ) : items.length === 0 ? (
        <p>휴지통이 비어 있어요</p>
      ) : (
        <div className="table-wrap">
          <table className="table" aria-label="휴지통 목록">
            <thead>
              <tr>
                <th scope="col">이름</th>
                <th scope="col">원래 위치</th>
                <th scope="col">삭제일</th>
                <th scope="col">영구 삭제 예정일</th>
                <th scope="col">
                  <span className="visually-hidden">관리</span>
                </th>
              </tr>
            </thead>
            <tbody>
              {items.map((item) => (
                <tr key={item.id}>
                  <td>{item.name}</td>
                  <td>{item.originalPath}</td>
                  <td>{item.trashedAt ? formatKstDate(item.trashedAt) : ''}</td>
                  <td>{item.purgeAt ? formatKstDate(item.purgeAt) : ''}</td>
                  <td>
                    <div className="table__actions">
                      {!isMobile && (
                      <button
                        type="button"
                        className="button button--quiet"
                        disabled={restore.isPending}
                        aria-label={`${item.name} 복구`}
                        onClick={() => {
                          setRestored(null)
                          restore.mutate(item.id ?? 0, { onSuccess: (result) => setRestored(result.name ?? '') })
                        }}
                      >
                        복구
                      </button>
                      )}
                      {!isMobile && (
                      <button type="button" className="button button--quiet" aria-label={`${item.name} 영구 삭제`} onClick={() => setDialog({ kind: 'purge', item })}>
                        영구 삭제
                      </button>
                      )}
                    </div>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
      {dialog?.kind === 'purge' && (
        <ConfirmModal
          title="영구 삭제"
          description={`"${dialog.item.name}"을(를) 영구 삭제할까요? 되돌릴 수 없어요.`}
          confirmLabel="영구 삭제"
          onConfirm={async () => {
            await purge.mutateAsync(dialog.item.id ?? 0)
            close()
          }}
          onClose={close}
        />
      )}
      {dialog?.kind === 'empty' && (
        <ConfirmModal
          title="휴지통 비우기"
          description="휴지통의 모든 항목을 영구 삭제할까요? 되돌릴 수 없어요."
          confirmLabel="비우기"
          onConfirm={async () => {
            await empty.mutateAsync()
            close()
          }}
          onClose={close}
        />
      )}
    </section>
  )
}
