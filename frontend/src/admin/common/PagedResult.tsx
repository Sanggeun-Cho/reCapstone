import type { UseQueryResult } from '@tanstack/react-query'
import type { ReactNode } from 'react'
import { QueryState } from '../../components/QueryState'
import type { PageRes } from '../api'
import { Pager } from './Pager'

interface Props<T> {
  query: UseQueryResult<PageRes<T>>
  page: number
  onPage: (page: number) => void
  /** 결과가 없을 때 문구 */
  empty: string
  children: (rows: T[]) => ReactNode
}

/** 쪽 번호 목록의 로딩·오류·빈 결과·표·페이지 이동을 한 곳에서 처리한다. */
export function PagedResult<T>({ query, page, onPage, empty, children }: Props<T>) {
  return (
    <QueryState query={query}>
      {(data) => {
        const rows = data.content ?? []
        if (rows.length === 0) return <p className="admin-empty">{empty}</p>
        return (
          <>
            {children(rows)}
            <Pager page={page} totalPages={data.totalPages ?? 1} onChange={onPage} />
          </>
        )
      }}
    </QueryState>
  )
}
