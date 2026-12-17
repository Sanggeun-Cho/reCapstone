import type { HandoverDetail } from './api'

export type Step = NonNullable<NonNullable<HandoverDetail['signatures']>[number]['step']>
export type CancelReason = NonNullable<NonNullable<HandoverDetail['cancellation']>['reason']>

export const STEP_LABEL: Record<Step, string> = { ASSIGNOR: '인계자', RECEIVER: '인수자', ADMIN: '관리자' }
export const STEPS: Step[] = ['ASSIGNOR', 'RECEIVER', 'ADMIN']

/** 진행 중인 상태 → 지금 서명할 단계 */
export const TURN_STEP: Record<string, Step> = { ASSIGNOR_TURN: 'ASSIGNOR', RECEIVER_TURN: 'RECEIVER', ADMIN_TURN: 'ADMIN' }

export const CANCEL_LABEL: Record<CancelReason, string> = {
  REJECTED: '거부',
  FORCED_REASSIGNMENT: '긴급 재지정',
  EXPIRED: '기한 만료',
  OPERATOR_CANCELLED: '운영자 취소',
}
