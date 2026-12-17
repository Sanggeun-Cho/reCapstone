import { http, HttpResponse } from 'msw'
import type { components } from '../api/schema'
import { server } from './server'

// FE-2(#57) 테스트가 함께 쓰는 목 데이터와 응답 등록 도구.

type Schemas = components['schemas']
export type SignatureTurn = Schemas['HandoverSignatureTurnRes']
export type MySpace = Schemas['SpaceMySpaceRes']
export type NotificationRes = Schemas['NotificationRes']
export type Invitation = Schemas['InvitationReceivedRes']

export const TURNS_URL = '*/api/v1/users/me/signature-turns'
export const SPACES_URL = '*/api/v1/users/me/dashboard/spaces'
export const NOTIFICATIONS_URL = '*/api/v1/notifications'
export const UNREAD_URL = '*/api/v1/notifications/unread-count'
export const READ_URL = '*/api/v1/notifications/:id/read'
export const READ_ALL_URL = '*/api/v1/notifications/read-all'
export const INVITATIONS_URL = '*/api/v1/users/me/invitations'

export function turn(id: number, overrides: Partial<SignatureTurn> = {}): SignatureTurn {
  return {
    handoverId: id,
    group: { id: 1, name: '재무팀' },
    space: { id: 10 + id, name: `회계 담당 ${id}` },
    assignor: { id: 2, name: '김인계', withdrawn: false },
    receiver: { id: 3, name: '이인수', withdrawn: false },
    status: 'RECEIVER_TURN',
    startedAt: '2026-12-16T01:00:00Z',
    expiresAt: '2026-12-24T05:00:00Z',
    ...overrides,
  }
}

export function mySpace(id: number, overrides: Partial<MySpace> = {}): MySpace {
  return {
    id,
    name: `스페이스 ${id}`,
    group: { id: 1, name: '재무팀' },
    assignee: { id: 1, name: '조상근' },
    myRole: 'ASSIGNEE',
    ...overrides,
  }
}

export function notification(id: number, overrides: Partial<NotificationRes> = {}): NotificationRes {
  return {
    id,
    type: 'SIGNATURE_TURN',
    message: `알림 문구 ${id}`,
    read: false,
    target: { type: 'HANDOVER', id: 9 },
    createdAt: '2026-12-17T01:00:00Z',
    ...overrides,
  }
}

export interface DashboardData {
  turns?: SignatureTurn[]
  /** sort=DEADLINE 요청(진행 중 인계 카드)에 주는 스페이스 */
  deadlineSpaces?: MySpace[]
  /** sort=RECENT 요청(최근 스페이스 카드)에 주는 스페이스 */
  recentSpaces?: MySpace[]
  notifications?: NotificationRes[]
  unread?: number
  invitations?: Invitation[]
}

function page(content: MySpace[]) {
  return { content, page: 1, size: 7, totalElements: content.length, totalPages: 1 }
}

/** 대시보드가 부르는 API를 모두 등록한다. 값을 주지 않은 목록은 빈 응답이다. 개별 응답은 이어서 server.use로 덮어쓴다. */
export function mockDashboardApi(data: DashboardData = {}) {
  server.use(
    http.get(TURNS_URL, () => HttpResponse.json({ items: data.turns ?? [] })),
    http.get(SPACES_URL, ({ request }) => {
      const sort = new URL(request.url).searchParams.get('sort')
      return HttpResponse.json(page(sort === 'DEADLINE' ? (data.deadlineSpaces ?? []) : (data.recentSpaces ?? [])))
    }),
    http.get(NOTIFICATIONS_URL, () => HttpResponse.json({ items: data.notifications ?? [] })),
    http.get(UNREAD_URL, () => HttpResponse.json({ count: data.unread ?? 0 })),
    http.get(INVITATIONS_URL, () => HttpResponse.json(data.invitations ?? [])),
  )
}
