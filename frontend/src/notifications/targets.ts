import type { NotificationRes } from './api'

type Target = NonNullable<NotificationRes['target']>
type NotificationType = NonNullable<NotificationRes['type']>

/** 알림이 가리키는 화면 경로. 대상이 없으면(볼 수 없게 된 그룹·스페이스) null이다. */
export function pathOfTarget(target: Target | undefined): string | null {
  if (!target?.type) return null
  switch (target.type) {
    case 'GROUP':
      return target.id === undefined ? null : `/groups/${target.id}`
    case 'SPACE':
      return target.id === undefined ? null : `/spaces/${target.id}`
    case 'HANDOVER':
      return target.id === undefined ? null : `/handovers/${target.id}`
    case 'INVITATION':
      return '/invitations'
  }
}

export type NotificationKind = 'invite' | 'member' | 'space' | 'handover' | 'sign' | 'warn'

/** 알림 유형 → 아이콘 종류와 라벨(정책 11.1). */
export const TYPE_INFO: Record<NotificationType, { kind: NotificationKind; label: string }> = {
  INVITED: { kind: 'invite', label: '초대' },
  INVITATION_ACCEPTED: { kind: 'invite', label: '초대 수락' },
  INVITATION_DECLINED: { kind: 'invite', label: '초대 거절' },
  INVITATION_CANCELLED: { kind: 'invite', label: '초대 취소' },
  MEMBER_REMOVED: { kind: 'member', label: '멤버 제거' },
  MEMBER_LEFT: { kind: 'member', label: '멤버 탈퇴' },
  GROUP_DELETED: { kind: 'warn', label: '그룹 삭제' },
  ASSIGNED: { kind: 'space', label: '담당 지정' },
  UNASSIGNED: { kind: 'space', label: '담당 해제' },
  OWNER_TRANSFERRED: { kind: 'member', label: 'OWNER 양도' },
  SPACE_DELETION_REQUESTED: { kind: 'space', label: '스페이스 삭제 요청' },
  SPACE_DELETION_APPROVED: { kind: 'space', label: '스페이스 삭제 승인' },
  SPACE_DELETION_REJECTED: { kind: 'space', label: '스페이스 삭제 거절' },
  SPACE_DELETION_EXPIRED: { kind: 'space', label: '스페이스 삭제 요청 만료' },
  SPACE_DELETION_WITHDRAWN: { kind: 'space', label: '스페이스 삭제 요청 철회' },
  HANDOVER_STARTED: { kind: 'handover', label: '인계 시작' },
  SIGNATURE_TURN: { kind: 'sign', label: '서명 차례' },
  HANDOVER_COMPLETED: { kind: 'handover', label: '인계 완료' },
  HANDOVER_CANCELLED: { kind: 'handover', label: '인계 취소' },
  HANDOVER_EXPIRING: { kind: 'warn', label: '인계 기한 임박' },
  GROUP_RESTORED: { kind: 'member', label: '그룹 복구' },
  SPACE_RESTORED: { kind: 'space', label: '스페이스 복구' },
  ASSIGNEE_CHANGED_BY_OPERATOR: { kind: 'space', label: '운영자 담당 변경' },
  ASSIGNEE_SUSPENDED: { kind: 'warn', label: '담당자 정지' },
}
