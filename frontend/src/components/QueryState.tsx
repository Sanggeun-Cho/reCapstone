import type { UseQueryResult } from '@tanstack/react-query'
import type { ReactNode } from 'react'

// Red 단계 자리. Green에서 구현한다.
export function QueryState<T>(_props: { query: UseQueryResult<T>; children: (data: T) => ReactNode }) {
  return null
}
