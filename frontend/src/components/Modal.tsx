import { useEffect, useId, useRef, type ReactNode } from 'react'

interface Props {
  title: string
  /** 요청을 보내는 중에는 Escape로 닫지 않는다 */
  busy?: boolean
  onClose: () => void
  children: ReactNode
}

/** 공용 대화 상자 틀. 열릴 때 첫 입력(없으면 취소 버튼)으로 포커스가 가고, 닫히면 연 버튼으로 돌아간다. */
export function Modal({ title, busy = false, onClose, children }: Props) {
  const titleId = useId()
  const body = useRef<HTMLDivElement>(null)

  useEffect(() => {
    const opener = document.activeElement instanceof HTMLElement ? document.activeElement : null
    const target = body.current?.querySelector<HTMLElement>('input, .button--quiet, button')
    target?.focus()
    return () => opener?.focus()
  }, [])
  useEffect(() => {
    const onKeyDown = (event: KeyboardEvent) => {
      if (event.key === 'Escape' && !busy) onClose()
    }
    document.addEventListener('keydown', onKeyDown)
    return () => document.removeEventListener('keydown', onKeyDown)
  }, [onClose, busy])

  return (
    <div className="modal-backdrop">
      <div className="sheet modal" role="dialog" aria-modal="true" aria-labelledby={titleId}>
        <h2 id={titleId} className="sheet__title">
          {title}
        </h2>
        <div ref={body} className="form">
          {children}
        </div>
      </div>
    </div>
  )
}
