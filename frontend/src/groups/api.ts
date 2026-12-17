import { useInfiniteQuery, useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { api } from '../api/client'
import type { components } from '../api/schema'

type Schemas = components['schemas']
export type GroupSummary = Schemas['GroupSummaryRes']
export type GroupDetail = Schemas['GroupDetailRes']
export type GroupMember = Schemas['GroupMemberRes']
export type GroupHistory = Schemas['GroupHistoryRes']
export type SentInvitation = Schemas['InvitationRes']
export type ReceivedInvitation = Schemas['InvitationReceivedRes']

// 키 구조: ['groups', 'list'] 목록, ['groups', id, ...] 한 그룹의 하위 데이터. ['groups']로 모두 무효화한다.
export const groupsKey = ['groups'] as const
export const groupKey = (id: string) => ['groups', id] as const

export function useGroups() {
  return useInfiniteQuery({
    queryKey: ['groups', 'list'],
    initialPageParam: undefined as string | undefined,
    queryFn: ({ pageParam }) =>
      api.get<Schemas['PageTokenCursorResGroupSummaryRes']>(`/groups${pageParam ? `?cursor=${encodeURIComponent(pageParam)}` : ''}`),
    getNextPageParam: (last) => last.nextCursor ?? undefined,
  })
}

export function useGroup(groupId: string) {
  return useQuery({ queryKey: groupKey(groupId), queryFn: () => api.get<GroupDetail>(`/groups/${groupId}`) })
}

export function useCreateGroup() {
  const client = useQueryClient()
  return useMutation({
    mutationFn: (name: string) => api.post<Schemas['GroupRes']>('/groups', { name }),
    onSuccess: () => client.invalidateQueries({ queryKey: groupsKey }),
  })
}

export function useRenameGroup(groupId: string) {
  const client = useQueryClient()
  return useMutation({
    mutationFn: (name: string) => api.patch<Schemas['GroupRes']>(`/groups/${groupId}`, { name }),
    onSuccess: () => client.invalidateQueries({ queryKey: groupsKey }),
  })
}
