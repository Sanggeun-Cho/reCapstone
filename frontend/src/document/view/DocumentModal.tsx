import type { ComponentProps } from 'react'
import { Modal } from '../../components/Modal'
import { HandoverDocumentView } from './HandoverDocumentView'

type ViewProps = ComponentProps<typeof HandoverDocumentView>

/** 읽기 화면을 모달로 연다(FE-5 미리보기). Esc나 닫기 버튼으로 닫는다. */
export function DocumentModal({ onClose, notice, ...view }: ViewProps & { onClose: () => void; notice?: string }) {
  return (
    <Modal title="미리보기" onClose={onClose}>
      <div className="doc-modal">
        {notice && <p className="notice">{notice}</p>}
        <HandoverDocumentView {...view} />
        <button type="button" className="button button--quiet" onClick={onClose}>
          닫기
        </button>
      </div>
    </Modal>
  )
}
