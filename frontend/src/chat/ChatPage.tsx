import { useQueryClient, type InfiniteData } from '@tanstack/react-query'
import { useEffect, useRef, useState } from 'react'
import { ApiError } from '../api/client'
import { messageOf } from '../api/errorMessages'
import { Skeleton } from '../components/Notices'
import { ErrorState } from '../components/QueryState'
import { useIsMobile } from '../hooks/useIsMobile'
import { useSpaceContext } from '../spaces/spaceContext'
import { askQuestion, chatHistoryKey, useChatHistory, useKnowledge, type ChatHistoryPage } from './api'
import { ChatInput, type ChatInputHandle } from './ChatInput'
import { KnowledgePanel } from './KnowledgePanel'
import { SourceList } from './SourceList'
import './chat.css'

const EXAMPLES = ['담당 업무의 주요 일정이 뭐예요?', '자주 연락하는 담당자가 누구예요?', '업무를 처음 시작하려면 어디부터 봐야 하나요?']

/** 스페이스 챗봇: 질문·답변과 근거 링크, 자료 반영 상태. 담당자만 쓴다(정책 6.1). */
export function ChatPage() {
  const { spaceId } = useSpaceContext()
  const client = useQueryClient()
  const isMobile = useIsMobile()
  const history = useChatHistory(spaceId)
  const knowledge = useKnowledge(spaceId)
  const inputRef = useRef<ChatInputHandle>(null)
  const endRef = useRef<HTMLDivElement>(null)
  const [pending, setPending] = useState<string | null>(null)
  const [askError, setAskError] = useState<unknown>(null)

  // 새 질문·답변이 생겼을 때만 아래로 스크롤한다(이전 기록을 불러올 때는 그대로 둔다)
  const latestId = history.data?.pages[0]?.items?.at(-1)?.id
  useEffect(() => {
    endRef.current?.scrollIntoView?.({ block: 'end' })
  }, [latestId, pending])

  if (history.error instanceof ApiError && history.error.status === 403) {
    return (
      <section className="state">
        <p>챗봇은 담당자만 사용할 수 있어요</p>
      </section>
    )
  }
  if (history.isError && !history.data) return <ErrorState error={history.error} onRetry={() => void history.refetch()} />
  if (history.isPending) return <Skeleton label="대화 기록을 불러오는 중" />

  // 첫 페이지가 가장 최근이므로, 이전 페이지를 앞에 두려면 페이지 순서를 뒤집는다
  const messages = [...history.data.pages].reverse().flatMap((page) => page.items ?? [])
  const unreflected = (knowledge.data?.problems ?? []).length
  const badRequest = askError instanceof ApiError && askError.status === 400
  const retryable = askError instanceof ApiError && (askError.status === 503 || askError.status === 504)

  async function submit(question: string) {
    setAskError(null)
    setPending(question)
    try {
      const reply = await askQuestion(spaceId, question)
      client.setQueryData<InfiniteData<ChatHistoryPage, number | null>>(chatHistoryKey(spaceId), (old) => {
        const [first, ...rest] = old?.pages ?? []
        if (!old || !first) return old
        return { ...old, pages: [{ ...first, items: [...(first.items ?? []), reply] }, ...rest] }
      })
    } catch (error) {
      setAskError(error)
      throw error
    } finally {
      setPending(null)
    }
  }

  return (
    <div className="chat">
      {knowledge.data && <KnowledgePanel knowledge={knowledge.data} defaultOpen={!isMobile} />}
      {history.hasNextPage && (
        <button type="button" className="button button--quiet" disabled={history.isFetchingNextPage} onClick={() => void history.fetchNextPage()}>
          이전 기록 더 보기
        </button>
      )}
      {messages.length === 0 && pending === null && (
        <div className="chat-empty">
          <p>아직 질문이 없어요</p>
          <div role="group" aria-label="예시 질문" className="chat-empty__examples">
            {EXAMPLES.map((example) => (
              <button key={example} type="button" className="button button--secondary" onClick={() => inputRef.current?.fill(example)}>
                {example}
              </button>
            ))}
          </div>
        </div>
      )}
      <div role="log" aria-label="대화 기록" className="chat-log">
        {messages.map((message) => (
          <div key={message.id} className="chat-turn">
            <p className="chat-bubble chat-bubble--question">{message.question}</p>
            <div className="chat-bubble chat-bubble--answer">
              <p>{message.answer}</p>
              <SourceList spaceId={spaceId} sources={message.sources} />
            </div>
          </div>
        ))}
        {pending !== null && (
          <div className="chat-turn">
            <p className="chat-bubble chat-bubble--question">{pending}</p>
            <p className="chat-bubble chat-bubble--answer" role="status">
              답변을 만드는 중
            </p>
          </div>
        )}
        <div ref={endRef} />
      </div>
      {unreflected > 0 && <p className="notice">반영되지 않은 자료가 있어요 ({unreflected}개). 답변에 빠질 수 있어요.</p>}
      {askError !== null && !badRequest && (
        <div className="notice notice--error" role="alert">
          {askError instanceof ApiError && askError.status === 429 ? (askError.detail ?? messageOf(askError)) : messageOf(askError)}
          {retryable && (
            <button type="button" className="button button--secondary" onClick={() => inputRef.current?.submit()}>
              다시 질문
            </button>
          )}
        </div>
      )}
      <ChatInput
        ref={inputRef}
        onSubmit={submit}
        busy={pending !== null}
        dock={isMobile}
        error={badRequest ? (askError.fieldErrors.find((item) => item.field === 'question')?.message ?? askError.detail ?? messageOf(askError)) : undefined}
      />
    </div>
  )
}
