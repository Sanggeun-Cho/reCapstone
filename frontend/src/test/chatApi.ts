import { http, HttpResponse } from 'msw'
import type { components } from '../api/schema'
import { server } from './server'

// FE-8(#63) 테스트가 함께 쓰는 목 데이터와 응답 등록 도구.

type Schemas = components['schemas']
export type ChatMessage = Schemas['ChatMessageRes']
export type ChatSource = Schemas['ChatSourceRes']
export type ChatKnowledge = Schemas['ChatKnowledgeRes']
export type ChatProblem = Schemas['ChatProblemRes']

export const CHAT_MESSAGES_URL = '*/api/v1/spaces/:spaceId/chat/messages'
export const CHAT_KNOWLEDGE_URL = '*/api/v1/spaces/:spaceId/chat/knowledge'

export function chatMessage(id: number, question: string, answer: string, sources: ChatSource[] = []): ChatMessage {
  return { id, question, answer, sources, createdAt: `2026-12-1${id % 10}T03:00:00Z` }
}

export function documentSource(overrides: Partial<ChatSource> = {}): ChatSource {
  return {
    type: 'DOCUMENT',
    documentId: 31,
    moduleId: 'm1',
    moduleTitle: '월 결산',
    state: 'FROZEN',
    ...overrides,
  }
}

export function fileSource(overrides: Partial<ChatSource> = {}): ChatSource {
  return { type: 'FILE', itemId: 20, name: '계약서.pdf', path: '/자료/계약서.pdf', page: 3, ...overrides }
}

export function knowledge(overrides: Partial<ChatKnowledge> = {}): ChatKnowledge {
  return {
    files: { done: 5, pending: 0, failed: 0, unsupported: 0 },
    problems: [],
    documents: [],
    ...overrides,
  }
}

export interface ChatScenario {
  /** 커서(첫 페이지는 null)에 맞는 대화 기록 한 페이지. 기본은 기록 없음 */
  history?: (cursor: string | null) => { items: ChatMessage[]; nextCursor?: number }
  knowledge?: ChatKnowledge
}

/** 챗봇 화면이 부르는 기록·자료 반영 상태 API를 등록한다. 질문(POST)은 테스트가 server.use로 따로 붙인다. */
export function mockChat(scenario: ChatScenario = {}) {
  const requests: { cursor: string | null }[] = []
  server.use(
    http.get(CHAT_MESSAGES_URL, ({ request }) => {
      const cursor = new URL(request.url).searchParams.get('cursor')
      requests.push({ cursor })
      return HttpResponse.json((scenario.history ?? (() => ({ items: [] })))(cursor))
    }),
    http.get(CHAT_KNOWLEDGE_URL, () => HttpResponse.json(scenario.knowledge ?? knowledge())),
  )
  return { requests }
}
