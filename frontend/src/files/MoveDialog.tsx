import { useState } from 'react'
import { Modal } from '../components/Modal'
import { FormAlert } from '../components/Notices'
import { ErrorState, LoadingState } from '../components/QueryState'
import { errorText } from '../lib/formErrors'
import { useItems, useMoveItem, type DriveItem } from './api'

interface Place {
  id: number
  name: string
}

/** 이동 창: 폴더를 따라 들어가 "여기로 이동"을 누른다. 옮기는 항목 자신은 목록에서 뺀다. */
export function MoveDialog({ spaceId, item, onClose }: { spaceId: string; item: DriveItem; onClose: () => void }) {
  const [trail, setTrail] = useState<Place[]>([])
  const current = trail.at(-1)
  const items = useItems(spaceId, current ? String(current.id) : null)
  const move = useMoveItem(spaceId, item.id ?? 0)
  const folders = (items.data ?? []).filter((entry) => entry.type === 'FOLDER' && entry.id !== item.id)

  return (
    <Modal title="이동" busy={move.isPending} onClose={onClose}>
      <p>
        현재 위치: 최상위{trail.map((place) => ` / ${place.name}`).join('')}
      </p>
      {move.error != null && <FormAlert>{errorText(move.error)}</FormAlert>}
      {items.isPending ? (
        <LoadingState label="폴더를 불러오는 중" />
      ) : items.isError ? (
        <ErrorState error={items.error} onRetry={() => void items.refetch()} />
      ) : (
        <ul className="move-list">
          {trail.length > 0 && (
            <li>
              <button type="button" className="button button--quiet" onClick={() => setTrail(trail.slice(0, -1))}>
                상위 폴더
              </button>
            </li>
          )}
          {folders.map((folder) => (
            <li key={folder.id}>
              <button type="button" className="link-button" onClick={() => setTrail([...trail, { id: folder.id ?? 0, name: folder.name ?? '' }])}>
                {folder.name}
              </button>
            </li>
          ))}
        </ul>
      )}
      <div className="form__actions">
        <button type="button" className="button button--primary" disabled={move.isPending} onClick={() => move.mutate(current?.id ?? null, { onSuccess: onClose })}>
          여기로 이동
        </button>
        <button type="button" className="button button--quiet" disabled={move.isPending} onClick={onClose}>
          취소
        </button>
      </div>
    </Modal>
  )
}
