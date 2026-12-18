import type { components } from '../api/schema'
import { HANDOVER_STATUS_LABEL } from '../dashboard/labels'
import { CANCEL_LABEL } from '../handover/labels'

type Schemas = components['schemas']
type Role = NonNullable<Schemas['OperatorUserRow']['role']>
export type OperationAction = NonNullable<Schemas['OperatorOperationLogRes']['action']>
export type TargetType = NonNullable<Schemas['OperatorOperationLogRes']['targetType']>
type HandoverStatus = NonNullable<Schemas['OperatorHandoverRow']['status']>
type CancelReason = NonNullable<Schemas['OperatorHandoverRow']['cancelReason']>

export const ROLE_LABEL: Record<Role, string> = { USER: '이용자', OPERATOR: '운영자' }

export const ACTION_LABEL: Record<OperationAction, string> = {
  OPERATOR_BOOTSTRAPPED: '운영자 최초 등록',
  OPERATOR_ADDED: '운영자 추가',
  GROUP_RESTORED: '그룹 복구',
  SPACE_RESTORED: '스페이스 복구',
  HANDOVER_CANCELLED: '인계 취소',
  ASSIGNEE_CHANGED: '담당자 변경',
  TWO_FACTOR_RESET: '2단계 인증 초기화',
  USER_SUSPENDED: '회원 정지',
  USER_UNSUSPENDED: '정지 해제',
}

export const TARGET_LABEL: Record<TargetType, string> = { USER: '회원', GROUP: '그룹', SPACE: '스페이스', HANDOVER: '인계' }

/** 대상 종류별 운영자 화면 경로 */
export const TARGET_PATH: Record<TargetType, string> = {
  USER: '/admin/users',
  GROUP: '/admin/groups',
  SPACE: '/admin/spaces',
  HANDOVER: '/admin/handovers',
}

export const CHANGE_TYPE_LABEL = { INITIAL: '최초 지정', HANDOVER: '인계 완료', FORCED: '긴급 재지정', REFILL: '공석 충원' } as const

/** 인계 상태 문구. 취소는 사유를 함께 보인다. */
export function handoverStatusText(status: HandoverStatus | undefined, reason: CancelReason | undefined): string {
  if (!status) return ''
  const base = HANDOVER_STATUS_LABEL[status]
  return status === 'CANCELED' && reason ? `${base} (${CANCEL_LABEL[reason]})` : base
}

export const ONGOING_STATUSES: readonly string[] = ['ASSIGNOR_TURN', 'RECEIVER_TURN', 'ADMIN_TURN']
