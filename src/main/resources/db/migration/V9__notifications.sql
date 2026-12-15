-- S7-b 알림 (정책 제11장, DESIGN_REVIEW.md 6.17)

-- 알림 메일 설정. 기본 켜짐 (정책 11.3 제2항)
ALTER TABLE users ADD COLUMN notification_mail_enabled BOOLEAN NOT NULL DEFAULT TRUE;

-- 만료 임박 알림을 인계마다 한 번만 만들기 위한 표시 (정책 11.1)
ALTER TABLE handover ADD COLUMN expiry_reminded_at TIMESTAMPTZ;

-- 알림. 받는 사람마다 한 행. 문구는 저장하지 않고 읽을 때 만든다.
-- 감사 필드와 deleted_at을 두지 않는다: 90일이 지나거나 받는 사람이 탈퇴하면 실제로 지운다 (AGENTS.md 엔티티 예외)
CREATE TABLE notification
(
    id            BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    recipient_id  BIGINT      NOT NULL REFERENCES users (id),
    type          VARCHAR(40) NOT NULL,
    actor_id      BIGINT REFERENCES users (id),
    group_id      BIGINT REFERENCES groups (id),
    space_id      BIGINT REFERENCES space (id),
    handover_id   BIGINT REFERENCES handover (id),
    invitation_id BIGINT REFERENCES invitation (id),
    target_type   VARCHAR(20),
    read_at       TIMESTAMPTZ,
    created_at    TIMESTAMPTZ NOT NULL,
    -- S8-b가 종류를 늘릴 때 새 V 파일로 이 제약을 바꾼다
    CONSTRAINT ck_notification_type CHECK (type IN (
        'INVITED', 'INVITATION_ACCEPTED', 'INVITATION_DECLINED', 'INVITATION_CANCELLED',
        'MEMBER_REMOVED', 'MEMBER_LEFT', 'GROUP_DELETED',
        'ASSIGNED', 'UNASSIGNED', 'OWNER_TRANSFERRED',
        'SPACE_DELETION_REQUESTED', 'SPACE_DELETION_APPROVED', 'SPACE_DELETION_REJECTED', 'SPACE_DELETION_EXPIRED',
        'SPACE_DELETION_WITHDRAWN',
        'HANDOVER_STARTED', 'SIGNATURE_TURN', 'HANDOVER_COMPLETED', 'HANDOVER_CANCELLED', 'HANDOVER_EXPIRING')),
    -- 대상 id의 계층: 인계는 스페이스·그룹, 스페이스와 초대는 그룹을 함께 가진다.
    -- 영구 삭제가 그룹·스페이스 id만으로 알림을 모두 찾고, 읽을 때 그룹 삭제를 놓치지 않게 한다
    CONSTRAINT ck_notification_handover_scope CHECK (handover_id IS NULL OR (space_id IS NOT NULL AND group_id IS NOT NULL)),
    CONSTRAINT ck_notification_space_scope CHECK (space_id IS NULL OR group_id IS NOT NULL),
    CONSTRAINT ck_notification_invitation_scope CHECK (invitation_id IS NULL OR group_id IS NOT NULL),
    -- 이동 대상이 있으면 그 대상의 id가 있어야 한다
    CONSTRAINT ck_notification_target CHECK (
        target_type IS NULL
            OR (target_type = 'GROUP' AND group_id IS NOT NULL)
            OR (target_type = 'SPACE' AND space_id IS NOT NULL)
            OR (target_type = 'HANDOVER' AND handover_id IS NOT NULL)
            OR (target_type = 'INVITATION' AND invitation_id IS NOT NULL))
);

-- 목록(커서, id 내림차순)과 안 읽은 수
CREATE INDEX ix_notification_recipient ON notification (recipient_id, id DESC);
CREATE INDEX ix_notification_unread ON notification (recipient_id) WHERE read_at IS NULL;
-- 90일 정리
CREATE INDEX ix_notification_created ON notification (created_at);
-- 영구 삭제 때 대상별 정리 (FK 검사도 이 색인을 쓴다)
CREATE INDEX ix_notification_group ON notification (group_id) WHERE group_id IS NOT NULL;
CREATE INDEX ix_notification_space ON notification (space_id) WHERE space_id IS NOT NULL;
CREATE INDEX ix_notification_handover ON notification (handover_id) WHERE handover_id IS NOT NULL;
CREATE INDEX ix_notification_invitation ON notification (invitation_id) WHERE invitation_id IS NOT NULL;
CREATE INDEX ix_notification_actor ON notification (actor_id) WHERE actor_id IS NOT NULL;

-- 알림 메일 할 일 (아웃박스). 보내면 지운다. 알림의 부속이라 알림과 함께 지운다(ON DELETE CASCADE)
CREATE TABLE notification_mail
(
    id              BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    notification_id BIGINT      NOT NULL UNIQUE REFERENCES notification (id) ON DELETE CASCADE,
    status          VARCHAR(10) NOT NULL CHECK (status IN ('PENDING', 'RUNNING', 'FAILED')),
    attempts        INT         NOT NULL DEFAULT 0 CHECK (attempts >= 0),
    next_attempt_at TIMESTAMPTZ NOT NULL,
    -- 실패 종류만 둔다. 메일 주소나 오류 본문은 넣지 않는다
    last_error_code VARCHAR(30),
    created_at      TIMESTAMPTZ NOT NULL,
    updated_at      TIMESTAMPTZ NOT NULL
);

CREATE INDEX ix_notification_mail_due ON notification_mail (status, next_attempt_at);

-- 삭제 요청 만료 작업이 기한이 지난 대기 요청을 찾는다 (handover의 ix_handover_expiry와 같은 역할)
CREATE INDEX ix_space_deletion_request_expiry ON space_deletion_request (expires_at) WHERE status = 'PENDING';
