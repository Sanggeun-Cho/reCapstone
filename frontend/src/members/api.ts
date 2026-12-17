import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { api } from '../api/client'
import { groupsKey, type GroupHistory, type GroupMember } from '../groups/api'
import type { Reauth } from '../components/ReauthModal'

export function useMembers(groupId: string, enabled = true) {
  return useQuery({ queryKey: ['groups', groupId, 'members'], enabled, queryFn: () => api.get<GroupMember[]>(`/groups/${groupId}/members`) })
}

export function useMemberHistory(groupId: string, enabled: boolean) {
  return useQuery({ queryKey: ['groups', groupId, 'history'], enabled, queryFn: () => api.get<GroupHistory[]>(`/groups/${groupId}/member-history`) })
}

/** 제거·떠나기·양도는 멤버 수와 내 역할까지 바꾸므로 그룹 관련 캐시를 모두 새로 받는다. */
function useGroupsRefresh() {
  const client = useQueryClient()
  return () => Promise.all([client.invalidateQueries({ queryKey: groupsKey }), client.invalidateQueries({ queryKey: ['dashboard'] })])
}

export function useRemoveMember(groupId: string) {
  const refresh = useGroupsRefresh()
  return useMutation({ mutationFn: (userId: number) => api.delete(`/groups/${groupId}/members/${userId}`), onSuccess: refresh })
}

/** 떠난 뒤의 캐시 정리는 화면을 옮긴 다음에 호출한 쪽이 한다(useForgetGroup). */
export function useLeaveGroup(groupId: string) {
  return useMutation({ mutationFn: () => api.delete(`/groups/${groupId}/members/me`) })
}

export function useTransferOwner(groupId: string) {
  const refresh = useGroupsRefresh()
  return useMutation({
    mutationFn: ({ userId, reauth }: { userId: number; reauth: Reauth }) => api.post(`/groups/${groupId}/owner-transfer`, { userId, reauth }),
    onSuccess: refresh,
  })
}
