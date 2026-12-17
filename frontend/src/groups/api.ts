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
  return useQuery({ queryKey: groupKey(groupId), enabled: groupId !== '', queryFn: () => api.get<GroupDetail>(`/groups/${groupId}`) })
}

/**
 * 삭제·떠난 그룹의 캐시를 정리한다. 화면을 목록으로 옮긴 **뒤에** 불러야 한다.
 * 먼저 무효화하면 아직 떠 있는 그룹 화면이 다시 조회해 404 안내가 잠깐 보인다.
 */
export function useForgetGroup(groupId: string) {
  const client = useQueryClient()
  return async () => {
    client.removeQueries({ queryKey: groupKey(groupId) })
    void client.invalidateQueries({ queryKey: ['dashboard'] })
    await client.invalidateQueries({ queryKey: ['groups', 'list'] })
  }
}

export function useCreateGroup() {
  const client = useQueryClient()
  return useMutation({
    mutationFn: (name: string) => api.post<Schemas['GroupRes']>('/groups', { name }),
    onSuccess: () => client.invalidateQueries({ queryKey: groupsKey }),
  })
}

/** 그룹 삭제. 캐시 정리는 화면을 옮긴 뒤 useForgetGroup으로 호출 쪽이 한다. */
export function useDeleteGroup(groupId: string) {
  return useMutation({
    mutationFn: (body: { confirmName: string; reauth: unknown }) => api.post(`/groups/${groupId}/deletion`, body),
  })
}

export function useRenameGroup(groupId: string) {
  const client = useQueryClient()
  return useMutation({
    mutationFn: (name: string) => api.patch<Schemas['GroupRes']>(`/groups/${groupId}`, { name }),
    onSuccess: () => client.invalidateQueries({ queryKey: groupsKey }),
  })
}
