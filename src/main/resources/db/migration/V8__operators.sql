-- S8-a 운영자 계정과 운영 기록 (정책 제10장)
-- 운영자 계정은 여기에 넣지 않는다. 저장소가 공개되어 있으므로 첫 운영자는 첫 실행 때 환경변수로 만든다 (정책 10.1 제2항).

-- 운영자는 운영 전용 계정이다. 이용자 계정을 운영자로 바꾸지 않는다 (정책 10.1 제1항)
ALTER TABLE users
    ADD COLUMN role VARCHAR(20) NOT NULL DEFAULT 'USER',
    ADD CONSTRAINT ck_users_role CHECK (role IN ('USER', 'OPERATOR'));

-- 운영 기록: 운영자가 서비스의 상태를 바꾼 작업 (정책 10.4).
-- 추가 전용이라 감사 필드와 deleted_at을 두지 않는다. 누가 언제 남겼는지는 operator_id·occurred_at이 담는다.
-- 대상(target_type, target_id)에는 FK를 걸지 않는다. 그룹·스페이스를 영구 삭제해도 운영 기록은 남는다 (10.4 제4항).
CREATE TABLE operation_log
(
    id          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    operator_id BIGINT       NOT NULL REFERENCES users (id),
    action      VARCHAR(40)  NOT NULL,
    target_type VARCHAR(20)  NOT NULL,
    target_id   BIGINT       NOT NULL,
    reason      VARCHAR(500) NOT NULL,
    occurred_at TIMESTAMPTZ  NOT NULL,
    -- S8-b가 작업을 늘릴 때 새 V 파일로 이 제약을 바꾼다
    CONSTRAINT ck_operation_log_action CHECK (action IN ('OPERATOR_BOOTSTRAPPED', 'OPERATOR_ADDED')),
    CONSTRAINT ck_operation_log_target_type CHECK (target_type IN ('USER', 'GROUP', 'SPACE', 'HANDOVER')),
    -- 공백 문자(스페이스, 탭, 줄바꿈)만 있는 사유는 거부한다(@NotBlank와 같게)
    CONSTRAINT ck_operation_log_reason CHECK (reason ~ '\S')
);

-- 보관 기간(1년)이 지난 행 정리
CREATE INDEX ix_operation_log_occurred ON operation_log (occurred_at);
-- 대상별·운영자별 조회 (S8-b)
CREATE INDEX ix_operation_log_target ON operation_log (target_type, target_id);
CREATE INDEX ix_operation_log_operator ON operation_log (operator_id, occurred_at DESC);

-- UPDATE는 언제나 거부하고, DELETE·TRUNCATE는 영구 삭제 트랜잭션(app.purge = 'on')에서만 허용한다 (V3 트리거 함수)
CREATE TRIGGER operation_log_append_only
    BEFORE UPDATE OR DELETE
    ON operation_log
    FOR EACH ROW
EXECUTE FUNCTION reject_append_only_modification();
CREATE TRIGGER operation_log_no_truncate
    BEFORE TRUNCATE
    ON operation_log
    FOR EACH STATEMENT
EXECUTE FUNCTION reject_append_only_modification();
