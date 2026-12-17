import { useQuery } from '@tanstack/react-query'
import { api } from '../api/client'
import type { components } from '../api/schema'

type Schemas = components['schemas']
export type SignatureTurn = Schemas['HandoverSignatureTurnRes']
export type MySpace = Schemas['SpaceMySpaceRes']
export type Invitation = Schemas['InvitationReceivedRes']

/** 내 서명 차례: 기한이 가까운 순(서버 기본값). */
export function useSignatureTurns() {
  return useQuery({
    queryKey: ['dashboard', 'signature-turns'],
    queryFn: async () => (await api.get<Schemas['PageCursorResHandoverSignatureTurnRes']>('/users/me/signature-turns')).items ?? [],
  })
}

/**
 * 대시보드 스페이스 첫 페이지(7개). 진행 중 인계는 전용 API가 없어, 기한 순(DEADLINE)으로 받으면
 * 진행 중 인계가 있는 스페이스가 앞에 오는 점을 쓴다.
 */
export function useDashboardSpaces(sort: 'DEADLINE' | 'RECENT') {
  return useQuery({
    queryKey: ['dashboard', 'spaces', sort],
    queryFn: async () => (await api.get<Schemas['PagePageResSpaceMySpaceRes']>(`/users/me/dashboard/spaces?sort=${sort}`)).content ?? [],
  })
}

export function useReceivedInvitations() {
  return useQuery({
    queryKey: ['dashboard', 'invitations'],
    queryFn: async () => (await api.get<Invitation[]>('/users/me/invitations')) ?? [],
  })
}
