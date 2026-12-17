import { useState } from 'react'
import { Link } from 'react-router'
import { Modal } from '../components/Modal'
import { ErrorState, LoadingState } from '../components/QueryState'
import { useItems } from '../files/api'
import { attachmentOf, type EditAttachment } from './model'

interface Props {
  spaceId: string
  attachments: EditAttachment[]
  onChange: (attachments: EditAttachment[]) => void
}

/** 모듈의 첨부 목록과 스페이스 드라이브에서 파일·폴더를 골라 붙이는 창. */
export function AttachmentPicker({ spaceId, attachments, onChange }: Props) {
  const [picking, setPicking] = useState(false)
  return (
    <div className="attachments">
      {attachments.length > 0 && (
        <ul className="attachments__list" aria-label="첨부 목록">
          {attachments.map((attachment) => (
            <li key={attachment.itemId} className="attachments__item">
              <span className="attachments__name">{attachment.name}</span>
              {attachment.kind === 'FOLDER' && <span className="tag">폴더</span>}
              <span className="attachments__path">{attachment.path}</span>
              {attachment.trashed && (
                <>
                  <span className="tag tag--danger">누락</span>
                  <Link to={`/spaces/${spaceId}/trash`}>휴지통에서 복구</Link>
                </>
              )}
              <button
                type="button"
                className="button button--quiet"
                aria-label={`${attachment.name} 제거`}
                onClick={() => onChange(attachments.filter((other) => other.itemId !== attachment.itemId))}
              >
                제거
              </button>
            </li>
          ))}
        </ul>
      )}
      <button type="button" className="button button--secondary" onClick={() => setPicking(true)}>
        첨부 추가
      </button>
      {picking && (
        <PickerModal
          spaceId={spaceId}
          attached={new Set(attachments.map((a) => a.itemId))}
          onPick={(attachment) => {
            onChange([...attachments, attachment])
            setPicking(false)
          }}
          onClose={() => setPicking(false)}
        />
      )}
    </div>
  )
}

interface Crumb {
  id: string
  name: string
}

function PickerModal({ spaceId, attached, onPick, onClose }: { spaceId: string; attached: Set<number | undefined>; onPick: (attachment: EditAttachment) => void; onClose: () => void }) {
  // 들어온 폴더를 직접 기억해 경로를 만든다(폴더 상세를 따로 받지 않는다)
  const [stack, setStack] = useState<Crumb[]>([])
  const folderId = stack.at(-1)?.id ?? null
  const items = useItems(spaceId, folderId)
  const here = `/${stack.map((crumb) => crumb.name).join('/')}`
  const pathOf = (name: string) => (stack.length === 0 ? `/${name}` : `${here}/${name}`)

  return (
    <Modal title="첨부할 파일 선택" onClose={onClose}>
      <p className="attachments__here">{stack.length === 0 ? '/' : here}</p>
      {stack.length > 0 && (
        <button type="button" className="button button--quiet" onClick={() => setStack(stack.slice(0, -1))}>
          상위 폴더
        </button>
      )}
      {items.isPending && <LoadingState />}
      {items.isError && <ErrorState error={items.error} onRetry={() => void items.refetch()} />}
      {items.data && items.data.length === 0 && <p>비어 있어요</p>}
      {items.data && items.data.length > 0 && (
        <ul className="attachments__browse">
          {items.data.map((item) => (
            <li key={item.id}>
              <span>{item.name}</span>
              {item.type === 'FOLDER' && (
                <button type="button" className="button button--quiet" aria-label={`${item.name} 열기`} onClick={() => setStack([...stack, { id: String(item.id), name: item.name ?? '' }])}>
                  열기
                </button>
              )}
              <button
                type="button"
                className="button button--secondary"
                aria-label={`${item.name} 선택`}
                disabled={attached.has(item.id)}
                onClick={() => onPick(attachmentOf(item, pathOf(item.name ?? '')))}
              >
                선택
              </button>
            </li>
          ))}
        </ul>
      )}
      <div className="form__actions">
        <button type="button" className="button button--quiet" onClick={onClose}>
          취소
        </button>
      </div>
    </Modal>
  )
}
