import { useInfiniteQuery, useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { api, ApiError } from '../api/client'
import type { components } from '../api/schema'

type Schemas = components['schemas']
export type SpaceDetail = Schemas['SpaceDetailRes']
export type SpaceSummary = Schemas['SpaceSummaryRes']
export type MySpace = Schemas['SpaceMySpaceRes']
export type AssignmentChange = Schemas['SpaceAssignmentChangeRes']
export type DeletionRequest = Schemas['SpaceDeletionRequestRes']
export type DeletionResult = Schemas['SpaceDeletionResultRes']

// 키 구조: ['spaces', id] 아래에 상세·인계·이력·파일·휴지통·삭제 요청을 둔다. ['spaces', id]로 한 스페이스를 모두 무효화한다.
export const spaceKey = (spaceId: string) => ['spaces', spaceId] as const
const lockKey = (spaceId: string) => ['spaces', spaceId, 'lock'] as const

export function useSpace(spaceId: string) {
  return useQuery({ queryKey: [...spaceKey(spaceId), 'detail'], enabled: spaceId !== '', queryFn: () => api.get<SpaceDetail>(`/spaces/${spaceId}`) })
}

const ONGOING = ['ASSIGNOR_TURN', 'RECEIVER_TURN', 'ADMIN_TURN']

/** 인계가 진행 중인지. 상세 응답에 인계 정보가 없어 최신 인계 기록 1건의 상태로 판단한다. */
export function useSpaceLocked(spaceId: string) {
  return useQuery({
    queryKey: lockKey(spaceId),
    enabled: spaceId !== '',
    queryFn: () => api.get<Schemas['PagePageResHandoverSummaryRes']>(`/spaces/${spaceId}/handovers?page=1&size=1`),
    select: (page) => ONGOING.includes(page.content?.[0]?.status ?? ''),
  })
}

export function useGroupSpaces(groupId: string, page: number) {
  return useQuery({
    queryKey: ['groups', groupId, 'spaces', page],
    queryFn: () => api.get<Schemas['PagePageResSpaceSummaryRes']>(`/groups/${groupId}/spaces?page=${page}`),
  })
}

export function useCreateSpace(groupId: string) {
  const client = useQueryClient()
  return useMutation({
    mutationFn: (name: string) => api.post<Schemas['SpaceRes']>(`/groups/${groupId}/spaces`, { name }),
    onSuccess: () => client.invalidateQueries({ queryKey: ['groups', groupId, 'spaces'] }),
  })
}

export function useRenameSpace(spaceId: string) {
  const client = useQueryClient()
  return useMutation({
    mutationFn: (name: string) => api.patch<Schemas['SpaceRes']>(`/spaces/${spaceId}`, { name }),
    onSuccess: () =>
      Promise.all([
        client.invalidateQueries({ queryKey: spaceKey(spaceId) }),
        client.invalidateQueries({ queryKey: ['groups'] }),
        client.invalidateQueries({ queryKey: ['me', 'spaces'] }),
        client.invalidateQueries({ queryKey: ['dashboard'] }),
      ]),
  })
}

export function useMySpaces() {
  return useInfiniteQuery({
    queryKey: ['me', 'spaces'],
    initialPageParam: undefined as string | undefined,
    queryFn: ({ pageParam }) => api.get<Schemas['PageTokenCursorResSpaceMySpaceRes']>(`/users/me/spaces${pageParam ? `?cursor=${encodeURIComponent(pageParam)}` : ''}`),
    getNextPageParam: (last) => last.nextCursor ?? undefined,
  })
}

export function useAssignmentChanges(spaceId: string, enabled: boolean) {
  return useQuery({
    queryKey: [...spaceKey(spaceId), 'changes'],
    enabled,
    queryFn: () => api.get<AssignmentChange[]>(`/spaces/${spaceId}/assignment-changes`),
  })
}

/** 담당자가 바뀌면 상세·이력·인계 잠금·대시보드·내 스페이스가 모두 달라진다. */
function useRefreshSpace(spaceId: string) {
  const client = useQueryClient()
  return () =>
    Promise.all([
      client.invalidateQueries({ queryKey: spaceKey(spaceId) }),
      client.invalidateQueries({ queryKey: ['dashboard'] }),
      client.invalidateQueries({ queryKey: ['me', 'spaces'] }),
    ])
}

export function useAssignAssignee(spaceId: string) {
  const refresh = useRefreshSpace(spaceId)
  return useMutation({ mutationFn: (userId: number) => api.put(`/spaces/${spaceId}/assignee`, { userId }), onSuccess: refresh })
}

export function useForceReassign(spaceId: string) {
  const refresh = useRefreshSpace(spaceId)
  return useMutation({
    mutationFn: (body: { userId?: number; reason: string }) => api.post(`/spaces/${spaceId}/forced-reassignment`, body),
    onSuccess: refresh,
  })
}

// --- 삭제 요청 ---

/** 대기 중인 삭제 요청. 없으면 백엔드가 404를 주므로 null로 바꾼다. */
export function useDeletionRequest(spaceId: string, enabled: boolean) {
  return useQuery({
    queryKey: [...spaceKey(spaceId), 'deletion'],
    enabled,
    queryFn: async () => {
      try {
        return await api.get<DeletionRequest>(`/spaces/${spaceId}/deletion-request`)
      } catch (error) {
        if (error instanceof ApiError && error.status === 404) return null
        throw error
      }
    },
  })
}

type ReauthBody = { reauth: { password?: string; code?: string } }

export function useRequestDeletion(spaceId: string) {
  const client = useQueryClient()
  return useMutation({
    mutationFn: (body: ReauthBody) => api.post<DeletionResult>(`/spaces/${spaceId}/deletion-request`, body),
    onSuccess: (result) => (result.deleted ? undefined : client.invalidateQueries({ queryKey: [...spaceKey(spaceId), 'deletion'] })),
  })
}

export function useApproveDeletion(spaceId: string) {
  return useMutation({ mutationFn: (body: ReauthBody) => api.post(`/spaces/${spaceId}/deletion-request/approve`, body) })
}

export function useRejectDeletion(spaceId: string) {
  const client = useQueryClient()
  return useMutation({
    mutationFn: (reason: string) => api.post(`/spaces/${spaceId}/deletion-request/reject`, reason ? { reason } : {}),
    onSuccess: () => client.invalidateQueries({ queryKey: [...spaceKey(spaceId), 'deletion'] }),
  })
}

export function useWithdrawDeletion(spaceId: string) {
  const client = useQueryClient()
  return useMutation({
    mutationFn: () => api.delete(`/spaces/${spaceId}/deletion-request`),
    onSuccess: () => client.invalidateQueries({ queryKey: [...spaceKey(spaceId), 'deletion'] }),
  })
}

/**
 * 삭제된 스페이스의 캐시를 정리한다. 화면을 옮긴 **뒤에** 불러야 한다(먼저 지우면 떠 있는 화면이 다시 조회해 404가 잠깐 보인다).
 */
export function useForgetSpace(spaceId: string) {
  const client = useQueryClient()
  return async () => {
    client.removeQueries({ queryKey: spaceKey(spaceId) })
    void client.invalidateQueries({ queryKey: ['dashboard'] })
    void client.invalidateQueries({ queryKey: ['me', 'spaces'] })
    await client.invalidateQueries({ queryKey: ['groups'] })
  }
}
