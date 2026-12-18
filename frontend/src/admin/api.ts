import { keepPreviousData, useQuery } from '@tanstack/react-query'
import { api } from '../api/client'

/** 운영자 API의 쪽 번호 응답. */
export interface PageRes<T> {
  content?: T[]
  page?: number
  totalPages?: number
  totalElements?: number
}

export const PAGE_SIZE = 20

/** 모든 운영자 조회의 캐시 키 머리. 변경 작업 뒤 ['operator']로 한꺼번에 무효화한다. */
export const operatorKey = ['operator'] as const

type Params = Record<string, string | number | undefined>

/** 빈 값은 빼고 쿼리 문자열을 만든다. */
export function queryString(params: Params): string {
  const search = new URLSearchParams()
  for (const [key, value] of Object.entries(params)) {
    if (value !== undefined && value !== '') search.set(key, String(value))
  }
  const text = search.toString()
  return text ? `?${text}` : ''
}

/** 쪽 번호 목록 조회. 쪽·필터를 바꾸는 동안에는 이전 목록을 그대로 보여 준다. */
export function useOperatorPage<T>(path: string, params: Params, enabled = true) {
  return useQuery({
    queryKey: [...operatorKey, path, params],
    enabled,
    queryFn: () => api.get<PageRes<T>>(`/operator${path}${queryString({ ...params, size: PAGE_SIZE })}`),
    placeholderData: keepPreviousData,
  })
}

/** 한 건 조회. */
export function useOperatorGet<T>(path: string, enabled = true) {
  return useQuery({ queryKey: [...operatorKey, path], enabled, queryFn: () => api.get<T>(`/operator${path}`) })
}
