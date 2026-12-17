import type { ChatKnowledge } from './api'

interface Props {
  knowledge: ChatKnowledge
  /** 처음에 펼쳐 둘지. 모바일은 접는다. */
  defaultOpen?: boolean
}

/** 자료 반영 상태: 파일 수 집계와 반영되지 않은 파일. */
export function KnowledgePanel({ knowledge, defaultOpen = true }: Props) {
  const files = knowledge.files
  const problems = knowledge.problems ?? []
  return (
    <details className="chat-panel" open={defaultOpen} aria-label="자료 반영 상태">
      <summary>자료 반영 상태</summary>
      <p className="chat-panel__counts">
        <span>완료 {files?.done ?? 0}</span> · <span>대기 {files?.pending ?? 0}</span> · <span>실패 {files?.failed ?? 0}</span> ·{' '}
        <span>지원 안 함 {files?.unsupported ?? 0}</span>
      </p>
      {problems.length > 0 && (
        <ul className="chat-panel__problems">
          {problems.map((problem) => (
            <li key={problem.itemId}>
              <strong>{problem.name}</strong>
              <span className="chat-sources__meta">{problem.path}</span>
              <span>{problem.message}</span>
            </li>
          ))}
        </ul>
      )}
    </details>
  )
}
