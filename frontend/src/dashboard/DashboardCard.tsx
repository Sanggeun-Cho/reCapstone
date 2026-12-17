import type { UseQueryResult } from '@tanstack/react-query'
import { useId, type ReactNode } from 'react'
import { useLoginRedirect } from '../app/useLoginRedirect'
import { Skeleton } from '../components/Notices'
import { ErrorState } from '../components/QueryState'

interface Props<T> {
  title: string
  query: UseQueryResult<T>
  /** 데이터가 비었으면 true. 빈 상태 안내를 대신 그린다. */
  isEmpty: (data: T) => boolean
  empty: ReactNode
  children: (data: T) => ReactNode
  /** 제목 옆 보조 표시(예: 안 읽은 수) */
  meta?: ReactNode
  className?: string
}

/** 대시보드 요약 카드. 카드마다 로딩·오류·빈 상태를 따로 가져, 한 API가 실패해도 나머지는 그대로 보인다. */
export function DashboardCard<T>({ title, query, isEmpty, empty, children, meta, className = '' }: Props<T>) {
  const headingId = useId()
  useLoginRedirect(query.error)
  return (
    <section aria-labelledby={headingId} className={`sheet dash-card ${className}`.trim()}>
      <div className="dash-card__head">
        <h2 id={headingId} className="sheet__title">
          {title}
        </h2>
        {meta}
      </div>
      {query.isPending ? (
        <Skeleton label={`${title}을 불러오는 중`} lines={2} />
      ) : query.isError ? (
        <ErrorState error={query.error} onRetry={() => void query.refetch()} />
      ) : isEmpty(query.data) ? (
        <div className="dash-card__empty">{empty}</div>
      ) : (
        children(query.data)
      )}
    </section>
  )
}
