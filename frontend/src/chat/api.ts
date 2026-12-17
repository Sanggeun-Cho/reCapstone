import { useInfiniteQuery, useQuery } from '@tanstack/react-query'
import { api } from '../api/client'
import type { components } from '../api/schema'
import { spaceKey } from '../spaces/api'

type Schemas = components['schemas']
export type ChatMessage = Schemas['ChatMessageRes']
export type ChatSource = Schemas['ChatSourceRes']
export type ChatKnowledge = Schemas['ChatKnowledgeRes']
export type ChatHistoryPage = Schemas['PageCursorResChatMessageRes']

export const chatHistoryKey = (spaceId: string) => [...spaceKey(spaceId), 'chat', 'messages'] as const

/** 대화 기록. 첫 페이지가 가장 최근이고, 다음 커서로 이전 기록을 거슬러 올라간다(페이지 안은 오래된 것부터). */
export function useChatHistory(spaceId: string) {
  return useInfiniteQuery({
    queryKey: chatHistoryKey(spaceId),
    initialPageParam: null as number | null,
    queryFn: ({ pageParam }) =>
      api.get<ChatHistoryPage>(`/spaces/${spaceId}/chat/messages${pageParam === null ? '' : `?cursor=${pageParam}`}`),
    getNextPageParam: (last) => last.nextCursor ?? undefined,
  })
}

export function useKnowledge(spaceId: string) {
  return useQuery({
    queryKey: [...spaceKey(spaceId), 'chat', 'knowledge'],
    queryFn: () => api.get<ChatKnowledge>(`/spaces/${spaceId}/chat/knowledge`),
  })
}

export function askQuestion(spaceId: string, question: string) {
  return api.post<ChatMessage>(`/spaces/${spaceId}/chat/messages`, { question })
}
