import { messageOf } from '../../api/errorMessages'
import { useOpenFile } from '../../files/api'
import type { ViewAttachment } from '../types'

/** 모듈에 붙은 첨부 목록. 파일을 누르면 새 창으로 연다. 휴지통에 있는 첨부는 "누락"으로 표시한다(정책 9.1). */
export function AttachmentList({ spaceId, attachments }: { spaceId: string; attachments: ViewAttachment[] }) {
  const open = useOpenFile(spaceId)
  if (attachments.length === 0) return null
  return (
    <div className="doc-attachments">
      <ul aria-label="첨부">
        {attachments.map((item, index) => (
          <li key={item.itemId ?? index} className="doc-attachments__item">
            {item.kind === 'FILE' && !item.trashed && item.itemId !== undefined ? (
              <button type="button" className="doc-attachments__open" disabled={open.isPending} onClick={() => open.mutate({ itemId: item.itemId!, inline: true })}>
                {item.name}
              </button>
            ) : (
              <span>{item.name}</span>
            )}
            <span className="doc-attachments__path">{item.path}</span>
            {item.trashed && <span className="doc-attachments__missing">누락</span>}
          </li>
        ))}
      </ul>
      {open.isError && (
        <p className="field__error no-print" role="alert">
          {messageOf(open.error)}
        </p>
      )}
    </div>
  )
}
