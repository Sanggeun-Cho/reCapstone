-- S5 인계 절차 (정책 제5장, DESIGN_REVIEW.md 6.12)

-- 인계 한 건. 인계자 → 인수자 → 관리자 순서로 서명한다. 서명 기록은 단계별 열에 둔다.
-- "진행 중"은 서명 단계(ASSIGNOR/RECEIVER/ADMIN_TURN)이고 now < expires_at인 것이다. 만료는 읽을 때 판정하고,
-- 정리 작업과 만료된 행을 건드리는 쓰기가 CANCELED(EXPIRED)로 정리한다
CREATE TABLE handover
(
    id                  BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    space_id            BIGINT       NOT NULL REFERENCES space (id),
    group_id            BIGINT       NOT NULL REFERENCES groups (id),
    -- 인계자: 시작할 때의 담당자
    assignor_id         BIGINT       NOT NULL REFERENCES users (id),
    -- 인수자. 완료·취소 기록에도 남으며 users만 참조하므로, 기록이 있어도 그 사람은 그룹을 떠날 수 있다
    receiver_id         BIGINT       NOT NULL REFERENCES users (id),
    -- 진행 중일 때만 인수자를 둔다. 아래 복합 FK로 인수자가 그룹 멤버임을 DB가 보장한다 (정책 4.4)
    ongoing_receiver_id BIGINT,
    status              VARCHAR(20)  NOT NULL
        CHECK (status IN ('ASSIGNOR_TURN', 'RECEIVER_TURN', 'ADMIN_TURN', 'COMPLETED', 'CANCELED')),
    -- 시작 시점의 인수인계서 (정책 5.2 제3항). 파일은 정보만 담는다
    snapshot            JSONB        NOT NULL,
    started_at          TIMESTAMPTZ  NOT NULL,
    -- 시작 + 기한 (정책 5.5). 서명해도 늘지 않는다
    expires_at          TIMESTAMPTZ  NOT NULL,
    assignor_signed_at  TIMESTAMPTZ,
    receiver_signed_at  TIMESTAMPTZ,
    admin_signed_at     TIMESTAMPTZ,
    -- 관리자 서명은 그 차례의 OWNER가 한다. 실제로 서명한 사람을 남긴다 (정책 5.3 제6항)
    admin_signer_id     BIGINT REFERENCES users (id),
    -- 완료·취소 시각. 기한 만료는 expires_at
    ended_at            TIMESTAMPTZ,
    cancel_reason       VARCHAR(30) CHECK (cancel_reason IN ('REJECTED', 'FORCED_REASSIGNMENT', 'EXPIRED')),
    -- 거부자 또는 긴급 재지정한 OWNER. 기한 만료는 NULL
    canceled_by         BIGINT REFERENCES users (id),
    rejection_reason    VARCHAR(500),
    created_at          TIMESTAMPTZ  NOT NULL,
    updated_at          TIMESTAMPTZ  NOT NULL,
    created_by          BIGINT,
    updated_by          BIGINT,
    deleted_at          TIMESTAMPTZ,
    CONSTRAINT fk_handover_receiver_member FOREIGN KEY (group_id, ongoing_receiver_id)
        REFERENCES group_member (group_id, user_id),
    CONSTRAINT ck_handover_ongoing_receiver CHECK (
        (status IN ('ASSIGNOR_TURN', 'RECEIVER_TURN', 'ADMIN_TURN') AND ongoing_receiver_id = receiver_id)
            OR (status IN ('COMPLETED', 'CANCELED') AND ongoing_receiver_id IS NULL)),
    CONSTRAINT ck_handover_ended CHECK (
        (status IN ('ASSIGNOR_TURN', 'RECEIVER_TURN', 'ADMIN_TURN') AND ended_at IS NULL AND cancel_reason IS NULL)
            OR (status = 'COMPLETED' AND ended_at IS NOT NULL AND cancel_reason IS NULL
                AND admin_signer_id IS NOT NULL)
            OR (status = 'CANCELED' AND ended_at IS NOT NULL AND cancel_reason IS NOT NULL)),
    CONSTRAINT ck_handover_rejection CHECK (rejection_reason IS NULL OR cancel_reason = 'REJECTED')
);

-- 스페이스당 서명 단계인 인계는 1건이다 (정책 5.1 제3항). 동시 시작은 스페이스 행 잠금으로 줄을 세우고, 이 인덱스가 마지막으로 막는다
CREATE UNIQUE INDEX uk_handover_ongoing ON handover (space_id)
    WHERE status IN ('ASSIGNOR_TURN', 'RECEIVER_TURN', 'ADMIN_TURN') AND deleted_at IS NULL;
-- 만료 정리 작업
CREATE INDEX ix_handover_expiry ON handover (status, expires_at);
-- 인계 기록 목록 (최신 시작 순)
CREATE INDEX ix_handover_space ON handover (space_id, started_at DESC);
-- 진행 중 인수자 조회 (권한 판정, 이탈·탈퇴 차단)
CREATE INDEX ix_handover_ongoing_receiver ON handover (ongoing_receiver_id) WHERE ongoing_receiver_id IS NOT NULL;
CREATE INDEX ix_handover_assignor ON handover (assignor_id);

-- 인계 완료로 고정한 문서는 그 인계를 가리킨다 (S4가 열만 만들었다)
ALTER TABLE handover_document
    ADD CONSTRAINT fk_handover_document_handover FOREIGN KEY (handover_id) REFERENCES handover (id);
