import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { api } from '../api/client'
import { groupsKey, type SentInvitation } from '../groups/api'

const sentKey = (groupId: string) => ['groups', groupId, 'invitations'] as const
// 받은 초대는 대시보드 카드와 같은 캐시(dashboard/api.ts)를 쓴다
const receivedKey = ['dashboard', 'invitations'] as const

export function useSentInvitations(groupId: string, enabled: boolean) {
  return useQuery({ queryKey: sentKey(groupId), enabled, queryFn: () => api.get<SentInvitation[]>(`/groups/${groupId}/invitations`) })
}

export function useInvite(groupId: string) {
  const client = useQueryClient()
  return useMutation({
    mutationFn: (email: string) => api.post<SentInvitation>(`/groups/${groupId}/invitations`, { email }),
    onSuccess: () => client.invalidateQueries({ queryKey: sentKey(groupId) }),
  })
}

export function useCancelInvitation(groupId: string) {
  const client = useQueryClient()
  return useMutation({
    mutationFn: (invitationId: number) => api.delete(`/groups/${groupId}/invitations/${invitationId}`),
    // 성공이든 409(이미 처리됨)든 서버 상태를 다시 불러온다
    onSettled: () => client.invalidateQueries({ queryKey: sentKey(groupId) }),
  })
}

export { useReceivedInvitations } from '../dashboard/api'

export function useRespondInvitation(action: 'accept' | 'decline') {
  const client = useQueryClient()
  return useMutation({
    mutationFn: (invitationId: number) => api.post(`/invitations/${invitationId}/${action}`),
    onSettled: async () => {
      await Promise.all([client.invalidateQueries({ queryKey: receivedKey }), client.invalidateQueries({ queryKey: groupsKey })])
    },
  })
}
