-- S8-b2 운영 변경·회원 정지 (정책 10.7, 10.8, DESIGN_REVIEW.md 6.21)

-- 회원 정지. 인증 상태(status)와 다른 축이라 열로 둔다. 인증을 마친 계정만 정지한다 (정책 10.8 제1항)
ALTER TABLE users ADD COLUMN suspended_at TIMESTAMPTZ;
ALTER TABLE users ADD CONSTRAINT ck_users_suspended_active CHECK (suspended_at IS NULL OR status = 'ACTIVE');

-- 운영자 취소 (정책 10.7 제4항). V6의 열 CHECK는 이름이 없어 PostgreSQL이 붙인 이름으로 지우고 이름을 붙여 다시 만든다.
-- 사유 문장은 거부만 남긴다(ck_handover_rejection 그대로)
ALTER TABLE handover DROP CONSTRAINT handover_cancel_reason_check;
ALTER TABLE handover ADD CONSTRAINT ck_handover_cancel_reason
    CHECK (cancel_reason IN ('REJECTED', 'FORCED_REASSIGNMENT', 'EXPIRED', 'OPERATOR_CANCELLED'));

-- 운영 변경 작업 (정책 10.7, 10.8)
ALTER TABLE operation_log DROP CONSTRAINT ck_operation_log_action;
ALTER TABLE operation_log ADD CONSTRAINT ck_operation_log_action CHECK (action IN (
    'OPERATOR_BOOTSTRAPPED', 'OPERATOR_ADDED',
    'GROUP_RESTORED', 'SPACE_RESTORED', 'HANDOVER_CANCELLED', 'ASSIGNEE_CHANGED',
    'TWO_FACTOR_RESET', 'USER_SUSPENDED', 'USER_UNSUSPENDED'));

-- 운영자 조치 알림 (정책 11.1). 모두 메일 없음
ALTER TABLE notification DROP CONSTRAINT ck_notification_type;
ALTER TABLE notification ADD CONSTRAINT ck_notification_type CHECK (type IN (
    'INVITED', 'INVITATION_ACCEPTED', 'INVITATION_DECLINED', 'INVITATION_CANCELLED',
    'MEMBER_REMOVED', 'MEMBER_LEFT', 'GROUP_DELETED',
    'ASSIGNED', 'UNASSIGNED', 'OWNER_TRANSFERRED',
    'SPACE_DELETION_REQUESTED', 'SPACE_DELETION_APPROVED', 'SPACE_DELETION_REJECTED', 'SPACE_DELETION_EXPIRED',
    'SPACE_DELETION_WITHDRAWN',
    'HANDOVER_STARTED', 'SIGNATURE_TURN', 'HANDOVER_COMPLETED', 'HANDOVER_CANCELLED', 'HANDOVER_EXPIRING',
    'GROUP_RESTORED', 'SPACE_RESTORED', 'ASSIGNEE_CHANGED_BY_OPERATOR', 'ASSIGNEE_SUSPENDED'));
