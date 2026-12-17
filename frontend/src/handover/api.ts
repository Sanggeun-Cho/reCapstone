import { useMutation, useQuery, useQueryClient, type QueryClient } from '@tanstack/react-query'
import { api, ApiError } from '../api/client'
import type { components } from '../api/schema'
import { spaceKey } from '../spaces/api'

type Schemas = components['schemas']
export type HandoverDetail = Schemas['HandoverDetailRes']
export type HandoverSummary = Schemas['HandoverSummaryRes']
export type HandoverUser = Schemas['HandoverUserRes']
export type Reauth = Schemas['AuthReauthReq']

const detailKey = (handoverId: string) => ['handovers', handoverId] as const
const listKey = (spaceId: string, page: number) => [...spaceKey(spaceId), 'handovers', page] as const

export function useHandover(handoverId: string) {
  return useQuery({ queryKey: detailKey(handoverId), queryFn: () => api.get<HandoverDetail>(`/handovers/${handoverId}`) })
}

export function useHandovers(spaceId: string, page: number) {
  return useQuery({
    queryKey: listKey(spaceId, page),
    queryFn: () => api.get<Schemas['PagePageResHandoverSummaryRes']>(`/spaces/${spaceId}/handovers?page=${page}`),
  })
}

/** 인계가 바뀌면 스페이스(잠금·담당자), 대시보드, 내 스페이스가 모두 달라진다. */
function refreshAround(client: QueryClient, spaceId: number | undefined) {
  void client.invalidateQueries({ queryKey: ['dashboard'] })
  void client.invalidateQueries({ queryKey: ['me', 'spaces'] })
  if (spaceId !== undefined) void client.invalidateQueries({ queryKey: spaceKey(String(spaceId)) })
}

export function useStartHandover(spaceId: string) {
  const client = useQueryClient()
  return useMutation({
    mutationFn: (receiverEmail: string) => api.post<HandoverDetail>(`/spaces/${spaceId}/handovers`, { receiverEmail }),
    onSuccess: (detail) => {
      if (detail.id !== undefined) client.setQueryData(detailKey(String(detail.id)), detail)
      refreshAround(client, Number(spaceId))
    },
  })
}

/** 서명·거부 응답은 바뀐 뒤의 상세다. 캐시에 바로 넣는다. */
function useAfterChange(handoverId: string) {
  const client = useQueryClient()
  return (detail: HandoverDetail) => {
    client.setQueryData(detailKey(handoverId), detail)
    refreshAround(client, detail.spaceId)
  }
}

export function useSign(handoverId: string) {
  const after = useAfterChange(handoverId)
  return useMutation({
    mutationFn: (reauth: Reauth) => api.post<HandoverDetail>(`/handovers/${handoverId}/signatures`, { reauth }),
    onSuccess: after,
  })
}

export function useReject(handoverId: string) {
  const after = useAfterChange(handoverId)
  return useMutation({
    mutationFn: (reason: string) => api.post<HandoverDetail>(`/handovers/${handoverId}/rejections`, { reason }),
    onSuccess: after,
  })
}

/** 차례가 아니거나 이미 끝난 인계라는 409. 서명·거부 창을 닫고 상태를 다시 받아 안내한다. */
export const STALE_CODES = ['HANDOVER_NOT_YOUR_TURN', 'HANDOVER_ENDED', 'HANDOVER_EXPIRED'] as const
export const isStale = (error: unknown): error is ApiError => error instanceof ApiError && error.status === 409 && STALE_CODES.some((code) => code === error.code)
/** 더는 서명·거부할 수 없는 인계(끝났거나 기한 만료) */
export const isEnded = (error: unknown) => isStale(error) && error.code !== 'HANDOVER_NOT_YOUR_TURN'

export function useRefetchHandover(handoverId: string) {
  const client = useQueryClient()
  return () => client.invalidateQueries({ queryKey: detailKey(handoverId) })
}
