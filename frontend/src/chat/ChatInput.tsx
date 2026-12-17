import { useId, useImperativeHandle, useState, type KeyboardEvent, type Ref } from 'react'

const QUESTION_MAX = 2000

export interface ChatInputHandle {
  fill: (text: string) => void
  submit: () => void
}

interface Props {
  /** 질문을 보낸다. reject하면 입력 내용을 되돌려 놓는다. */
  onSubmit: (question: string) => Promise<unknown>
  /** 답변을 기다리는 중이면 true. 새 질문을 보내지 못하게 한다. */
  busy?: boolean
  /** 서버가 돌려준 입력 오류(400) */
  error?: string | undefined
  /** 모바일에서 화면 아래에 고정한다 */
  dock?: boolean
  ref?: Ref<ChatInputHandle>
}

/** 질문 입력. 보내는 즉시 비우고, 보내기가 실패하면 비어 있을 때에 한해 내용을 되돌린다. */
export function ChatInput({ onSubmit, busy = false, error, dock = false, ref }: Props) {
  const [text, setText] = useState('')
  const noteId = useId()
  const canSend = text.trim() !== '' && !busy

  function send() {
    const question = text
    if (question.trim() === '' || busy) return
    setText('')
    onSubmit(question).catch(() => setText((current) => (current === '' ? question : current)))
  }

  useImperativeHandle(ref, () => ({ fill: setText, submit: send }))

  function onKeyDown(event: KeyboardEvent<HTMLTextAreaElement>) {
    if (event.key === 'Enter' && !event.shiftKey && !event.nativeEvent.isComposing) {
      event.preventDefault()
      send()
    }
  }

  return (
    <form
      className={dock ? 'chat-input chat-input--dock' : 'chat-input'}
      aria-label="질문 입력"
      onSubmit={(event) => {
        event.preventDefault()
        send()
      }}
    >
      <textarea
        className="input chat-input__box"
        aria-label="질문"
        rows={2}
        maxLength={QUESTION_MAX}
        value={text}
        onChange={(event) => setText(event.target.value)}
        onKeyDown={onKeyDown}
        aria-invalid={error ? true : undefined}
        aria-describedby={error ? noteId : undefined}
      />
      <button type="submit" className="button button--primary" disabled={!canSend}>
        보내기
      </button>
      {error && (
        <p id={noteId} className="field__error chat-input__error" aria-live="polite">
          {error}
        </p>
      )}
    </form>
  )
}
