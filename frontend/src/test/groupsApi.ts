import { http, HttpResponse } from 'msw'
import type { components } from '../api/schema'
import { csrfHandler, ME } from './api'
import { NOTIFICATIONS_URL, UNREAD_URL } from './dashboardApi'
import { server } from './server'

// FE-3(#58) 테스트가 함께 쓰는 목 데이터와 응답 등록 도구.

type Schemas = components['schemas']
export type GroupSummary = Schemas['GroupSummaryRes']
export type GroupDetail = Schemas['GroupDetailRes']
export type GroupMember = Schemas['GroupMemberRes']
export type GroupHistory = Schemas['GroupHistoryRes']
export type SentInvitation = Schemas['InvitationRes']
export type ReceivedInvitation = Schemas['InvitationReceivedRes']

export const GROUPS_URL = '*/api/v1/groups'
export const GROUP_URL = '*/api/v1/groups/:groupId'
export const DELETION_URL = '*/api/v1/groups/:groupId/deletion'
export const GROUP_INVITATIONS_URL = '*/api/v1/groups/:groupId/invitations'
export const GROUP_INVITATION_URL = '*/api/v1/groups/:groupId/invitations/:invitationId'
export const MEMBERS_URL = '*/api/v1/groups/:groupId/members'
export const LEAVE_URL = '*/api/v1/groups/:groupId/members/me'
export const MEMBER_URL = '*/api/v1/groups/:groupId/members/:userId'
export const HISTORY_URL = '*/api/v1/groups/:groupId/member-history'
export const TRANSFER_URL = '*/api/v1/groups/:groupId/owner-transfer'
export const MY_INVITATIONS_URL = '*/api/v1/users/me/invitations'
export const ACCEPT_URL = '*/api/v1/invitations/:invitationId/accept'
export const DECLINE_URL = '*/api/v1/invitations/:invitationId/decline'

/** ME(id 1, 조상근)가 로그인한 상태로, 앱 틀(헤더 알림)이 부르는 API까지 등록한다. */
export function mockSignedIn(overrides: Partial<typeof ME> = {}) {
  server.use(
    csrfHandler,
    http.get('*/api/v1/users/me', () => HttpResponse.json({ ...ME, ...overrides })),
    http.get(NOTIFICATIONS_URL, () => HttpResponse.json({ items: [] })),
    http.get(UNREAD_URL, () => HttpResponse.json({ count: 0 })),
  )
}

export function groupSummary(id: number, name: string, owner: boolean): GroupSummary {
  return { id, name, owner }
}

/** owner 기본값은 ME(id 1). 다른 사람이 OWNER인 그룹은 owner.id를 바꿔 만든다. */
export function groupDetail(overrides: Partial<GroupDetail> = {}): GroupDetail {
  return { id: 1, name: '재무팀', memberCount: 3, owner: { id: 1, name: '조상근' }, ...overrides }
}

export function member(userId: number, name: string, overrides: Partial<GroupMember> = {}): GroupMember {
  return {
    userId,
    name,
    email: `user${userId}@example.com`,
    workPhone: '010-0000-0000',
    owner: false,
    joinedAt: '2026-12-01T00:00:00Z',
    ...overrides,
  }
}

/** 멤버 3명: 조상근(OWNER, id 1), 김인계(2), 이인수(3). */
export const MEMBERS: GroupMember[] = [
  member(1, '조상근', { owner: true, joinedAt: '2026-12-01T00:00:00Z' }),
  member(2, '김인계', { joinedAt: '2026-12-05T00:00:00Z' }),
  member(3, '이인수', { joinedAt: '2026-12-10T00:00:00Z' }),
]

export function sentInvitation(id: number, email: string): SentInvitation {
  return { id, email, expiresAt: '2026-12-24T05:00:00Z' }
}

export function receivedInvitation(id: number, groupName: string, inviterName = '조상근'): ReceivedInvitation {
  return { id, groupId: 10 + id, groupName, inviterName, expiresAt: '2026-12-24T05:00:00Z' }
}
