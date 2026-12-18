import { http, HttpResponse } from 'msw'
import type { components } from '../api/schema'
import { csrfHandler, ME } from './api'
import { server } from './server'

// FE-9(#64) 테스트가 함께 쓰는 목 데이터와 응답 등록 도구.

type Schemas = components['schemas']
export type StatsOverview = Schemas['OperatorStatsOverviewRes']
export type StatsTrends = Schemas['OperatorStatsTrendsRes']
export type UserRow = Schemas['OperatorUserRow']
export type UserDetail = Schemas['OperatorUserDetailRes']
export type GroupRow = Schemas['OperatorGroupRow']
export type GroupDetail = Schemas['OperatorGroupDetailRes']
export type SpaceDetail = Schemas['OperatorSpaceDetailRes']
export type HandoverRow = Schemas['OperatorHandoverRow']
export type HandoverDetail = Schemas['HandoverDetailRes']
export type ChatArchive = Schemas['OperatorChatArchiveRes']
export type OperationLog = Schemas['OperatorOperationLogRes']

const OP = '*/api/v1/operator'
export const OVERVIEW_URL = `${OP}/stats/overview`
export const TRENDS_URL = `${OP}/stats/trends`
export const USERS_URL = `${OP}/users`
export const USER_URL = `${OP}/users/:userId`
export const SUSPENSION_URL = `${OP}/users/:userId/suspension`
export const RELEASE_URL = `${OP}/users/:userId/suspension/release`
export const TWO_FACTOR_RESET_URL = `${OP}/users/:userId/two-factor/reset`
export const GROUPS_URL = `${OP}/groups`
export const GROUP_URL = `${OP}/groups/:groupId`
export const GROUP_HISTORY_URL = `${OP}/groups/:groupId/member-history`
export const GROUP_RESTORE_URL = `${OP}/groups/:groupId/restore`
export const SPACE_URL = `${OP}/spaces/:spaceId`
export const SPACE_RESTORE_URL = `${OP}/spaces/:spaceId/restore`
export const SPACE_ASSIGNEE_URL = `${OP}/spaces/:spaceId/assignee`
export const SPACE_CHANGES_URL = `${OP}/spaces/:spaceId/assignment-changes`
export const SPACE_HANDOVERS_URL = `${OP}/spaces/:spaceId/handovers`
export const CHAT_ARCHIVES_URL = `${OP}/spaces/:spaceId/chat-archives`
export const HANDOVERS_URL = `${OP}/handovers`
export const HANDOVER_URL = `${OP}/handovers/:handoverId`
export const CANCELLATION_URL = `${OP}/handovers/:handoverId/cancellation`
export const LOGS_URL = `${OP}/operation-logs`
export const OPERATORS_URL = `${OP}/operators`

export const OPERATOR_ME = { ...ME, id: 1, name: '운영자', role: 'OPERATOR', twoFactorEnabled: true } as const

/** 운영자(2단계 인증 확인을 마친 세션)로 로그인한 상태. */
export function mockOperator(overrides: Partial<typeof ME> = {}) {
  server.use(
    csrfHandler,
    http.get('*/api/v1/users/me', () => HttpResponse.json({ ...OPERATOR_ME, ...overrides })),
  )
}

export const NO_CONTENT = () => new HttpResponse(null, { status: 204 })

export function pageOf<T>(content: T[], overrides: Partial<{ page: number; size: number; totalElements: number; totalPages: number }> = {}) {
  return { content, page: 1, size: 20, totalElements: content.length, totalPages: 1, ...overrides }
}

/** 요청 본문과 쿼리를 기록하는 응답 등록. 호출 기록은 calls에 쌓인다. */
export function record(method: 'get' | 'post' | 'put', url: string, respond: (call: Call) => Response | Promise<Response>) {
  const calls: Call[] = []
  const handler = http[method](url, async ({ request, params }) => {
    const text = method === 'get' ? '' : await request.text()
    const call: Call = { search: new URL(request.url).searchParams, body: text ? (JSON.parse(text) as Record<string, unknown>) : undefined, params: params as Record<string, string> }
    calls.push(call)
    return respond(call)
  })
  server.use(handler)
  return calls
}

export interface Call {
  search: URLSearchParams
  body: Record<string, unknown> | undefined
  params: Record<string, string>
}

export const ref = (id: number, name: string, withdrawn = false) => ({ id, name, withdrawn })

export function overview(overrides: Partial<StatsOverview> = {}): StatsOverview {
  return {
    generatedAt: '2026-12-18T00:00:00Z',
    users: { active: 120, withdrawn: 7, twoFactorEnabled: 90, operators: 3 },
    groups: { active: 14, archived: 2 },
    spaces: { active: 31, archived: 4, unassigned: 5 },
    handovers: { ongoing: 6 },
    files: { count: 482, totalBytes: 5_242_880 },
    knowledge: { pending: 8, failed: 1, unsupported: 2 },
    ...overrides,
  }
}

export function trends(overrides: Partial<StatsTrends> = {}): StatsTrends {
  return {
    unit: 'DAY',
    from: '2026-11-19',
    to: '2026-12-18',
    zone: 'Asia/Seoul',
    buckets: [
      { start: '2026-12-17', end: '2026-12-17', signups: 4, withdrawals: 1, handoversStarted: 2, handoversCompleted: 1, handoversCanceled: 0, handoversExpired: 0, chatQuestions: 15 },
      { start: '2026-12-18', end: '2026-12-18', signups: 6, withdrawals: 0, handoversStarted: 3, handoversCompleted: 2, handoversCanceled: 1, handoversExpired: 0, chatQuestions: 21 },
    ],
    ...overrides,
  }
}

export function userRow(id: number, name: string, overrides: Partial<UserRow> = {}): UserRow {
  return { id, email: `user${id}@example.com`, name, role: 'USER', status: 'ACTIVE', twoFactorEnabled: false, suspended: false, createdAt: '2026-11-01T00:00:00Z', ...overrides }
}

export function userDetail(overrides: Partial<UserDetail> = {}): UserDetail {
  return {
    id: 7,
    email: 'kim@example.com',
    name: '김인계',
    workPhone: '010-1111-2222',
    role: 'USER',
    status: 'ACTIVE',
    twoFactorEnabled: true,
    suspended: false,
    createdAt: '2026-11-01T00:00:00Z',
    groups: [{ id: 3, name: '재무팀', owner: true, archived: false }],
    assignedSpaces: [{ id: 5, name: '월말 정산', groupId: 3, archived: false }],
    ...overrides,
  }
}

export function groupRow(id: number, name: string, overrides: Partial<GroupRow> = {}): GroupRow {
  return { id, name, owner: ref(7, '김인계'), memberCount: 4, spaceCount: 2, createdAt: '2026-11-01T00:00:00Z', ...overrides }
}

export function groupDetail(overrides: Partial<GroupDetail> = {}): GroupDetail {
  return {
    id: 3,
    name: '재무팀',
    owner: ref(7, '김인계'),
    creator: ref(7, '김인계'),
    createdAt: '2026-11-01T00:00:00Z',
    ownerWithdrawn: false,
    members: [
      { userId: 7, name: '김인계', email: 'kim@example.com', owner: true, withdrawn: false, joinedAt: '2026-11-01T00:00:00Z' },
      { userId: 8, name: '박인수', email: 'park@example.com', owner: false, withdrawn: false, joinedAt: '2026-11-02T00:00:00Z' },
    ],
    spaces: [{ id: 5, name: '월말 정산', assignee: ref(7, '김인계') }],
    ...overrides,
  }
}

/** 보관 중인 그룹(삭제 시각과 복구 기한이 있다). */
export function archivedGroup(overrides: Partial<GroupDetail> = {}): GroupDetail {
  return groupDetail({ deletedAt: '2026-12-10T00:00:00Z', restoreDeadline: '2027-01-09T00:00:00Z', ...overrides })
}

export function spaceDetail(overrides: Partial<SpaceDetail> = {}): SpaceDetail {
  return { id: 5, name: '월말 정산', group: { id: 3, name: '재무팀' }, assignee: ref(7, '김인계'), createdAt: '2026-11-01T00:00:00Z', ...overrides }
}

/** 담당자가 없는 스페이스(assignee 키 자체가 없다). */
export function unassignedSpace(overrides: Partial<SpaceDetail> = {}): SpaceDetail {
  const detail = spaceDetail(overrides)
  delete detail.assignee
  return detail
}

export function handoverRow(id: number, overrides: Partial<HandoverRow> = {}): HandoverRow {
  return {
    id,
    status: 'RECEIVER_TURN',
    group: { id: 3, name: '재무팀' },
    space: { id: 5, name: '월말 정산' },
    archived: false,
    assignor: ref(7, '김인계'),
    receiver: ref(8, '박인수'),
    startedAt: '2026-12-15T00:00:00Z',
    expiresAt: '2026-12-29T00:00:00Z',
    ...overrides,
  }
}

export function handoverDetail(overrides: Partial<HandoverDetail> = {}): HandoverDetail {
  return {
    id: 9,
    spaceId: 5,
    status: 'RECEIVER_TURN',
    assignor: ref(7, '김인계'),
    receiver: ref(8, '박인수'),
    startedAt: '2026-12-15T00:00:00Z',
    expiresAt: '2026-12-29T00:00:00Z',
    signatures: [],
    ...overrides,
  }
}

export function chatArchive(id: number, overrides: Partial<ChatArchive> = {}): ChatArchive {
  return { id, user: ref(8, '박인수'), question: '정산 마감일이 언제예요?', answer: '매월 말일입니다.', askedAt: '2026-12-01T00:00:00Z', resetAt: '2026-12-10T00:00:00Z', sources: [], ...overrides }
}

export function logRow(id: number, overrides: Partial<OperationLog> = {}): OperationLog {
  return { id, operator: ref(1, '운영자'), action: 'USER_SUSPENDED', targetType: 'USER', targetId: 7, reason: '약관 위반 신고', occurredAt: '2026-12-17T05:00:00Z', ...overrides }
}
