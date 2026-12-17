import type { components } from '../api/schema'

type HandoverStatus = NonNullable<components['schemas']['SpaceOngoingHandoverRes']['status']>

/** 인계 상태 → 한국어 라벨(정책 5.3, 5.4). */
export const HANDOVER_STATUS_LABEL: Record<HandoverStatus, string> = {
  ASSIGNOR_TURN: '인계자 차례',
  RECEIVER_TURN: '인수자 차례',
  ADMIN_TURN: '관리자 차례',
  COMPLETED: '완료',
  CANCELED: '취소',
}
