import { useQuery } from '@tanstack/react-query'
import { api } from '../api/client'
import type { components } from '../api/schema'

export type Me = components['schemas']['UserDetailRes']

export const meQueryKey = ['users', 'me'] as const

/** 로그인 상태 확인. 401이면 로그인하지 않은 것으로 본다. */
export function useMe() {
  return useQuery({
    queryKey: meQueryKey,
    queryFn: () => api.get<Me>('/users/me'),
    staleTime: 60_000,
  })
}
