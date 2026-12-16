import type { UseQueryResult } from '@tanstack/react-query'
import type { ReactNode } from 'react'
import { messageOf } from '../api/errorMessages'

interface Props<T> {
  query: UseQueryResult<T>
  children: (data: T) => ReactNode
}

/** 쿼리의 로딩·오류 상태를 같은 모양으로 보여 준다. 성공하면 children에 데이터를 넘긴다. */
export function QueryState<T>({ query, children }: Props<T>) {
  if (query.isPending) return <LoadingState />
  if (query.isError) return <ErrorState error={query.error} onRetry={() => void query.refetch()} />
  return <>{children(query.data)}</>
}

export function LoadingState({ label = '불러오는 중' }: { label?: string }) {
  return (
    <div className="state state--loading" role="status">
      <span className="state__spinner" aria-hidden="true" />
      <span>{label}…</span>
    </div>
  )
}

export function ErrorState({ error, onRetry }: { error: unknown; onRetry: () => void }) {
  return (
    <div className="state state--error" role="alert">
      <p>{messageOf(error)}</p>
      <button type="button" className="button button--secondary" onClick={onRetry}>
        다시 시도
      </button>
    </div>
  )
}
