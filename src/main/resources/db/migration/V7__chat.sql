-- S6 챗봇 (정책 제6장, DESIGN_REVIEW.md 6.13)

-- 챗봇이 찾는 자료의 조각. 원본 자료에서 다시 만들 수 있는 파생 데이터라 행을 실제로 지우고 감사 필드를 두지 않는다.
-- 파일 조각은 drive_item_id, 인수인계서 조각은 document_id·module_id를 채운다.
-- 스페이스 단위 정리는 space_id 일반 FK가 강제한다: 영구 삭제 작업이 파일·문서 행보다 먼저 지워야 한다.
-- 파일 FK만 전파 삭제다. S3가 파일 행을 지운 뒤에 이벤트를 내므로, 일반 FK면 S3의 영구 삭제가 막힌다
CREATE TABLE knowledge_chunk
(
    id            BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    space_id      BIGINT      NOT NULL REFERENCES space (id),
    source_type   VARCHAR(10) NOT NULL CHECK (source_type IN ('FILE', 'DOCUMENT')),
    drive_item_id BIGINT REFERENCES drive_item (id) ON DELETE CASCADE,
    document_id   BIGINT REFERENCES handover_document (id),
    module_id     UUID,
    -- 자료 안에서의 순서. 문서는 모듈 안에서의 순서다
    chunk_index   INT         NOT NULL,
    content       TEXT        NOT NULL,
    -- 파일은 그 조각 내용의 해시, 문서는 모듈 텍스트의 해시(바뀐 모듈만 다시 반영한다)
    content_hash  VARCHAR(64) NOT NULL,
    embedding     VECTOR(1024) NOT NULL,
    -- 파일에서 나온 쪽 번호. 알 수 없으면 null
    page          INT,
    created_at    TIMESTAMPTZ NOT NULL,
    CONSTRAINT ck_knowledge_chunk_source CHECK (
        (source_type = 'FILE' AND drive_item_id IS NOT NULL AND document_id IS NULL AND module_id IS NULL)
            OR (source_type = 'DOCUMENT' AND drive_item_id IS NULL AND document_id IS NOT NULL AND module_id IS NOT NULL))
);

CREATE INDEX ix_knowledge_chunk_space ON knowledge_chunk (space_id);
CREATE INDEX ix_knowledge_chunk_item ON knowledge_chunk (drive_item_id) WHERE drive_item_id IS NOT NULL;
CREATE INDEX ix_knowledge_chunk_document ON knowledge_chunk (document_id, module_id) WHERE document_id IS NOT NULL;
CREATE INDEX ix_knowledge_chunk_embedding ON knowledge_chunk USING hnsw (embedding vector_cosine_ops);

-- 자료 반영 할 일 (아웃박스). 업무 트랜잭션 안에서 PENDING으로 쓰고, 처리기가 커밋 뒤에 실행한다 (작업 대기열, 감사 필드 없음).
-- 파일마다, 문서마다 한 행이다
CREATE TABLE embedding_job
(
    id              BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    space_id        BIGINT      NOT NULL REFERENCES space (id),
    source_type     VARCHAR(10) NOT NULL CHECK (source_type IN ('FILE', 'DOCUMENT')),
    drive_item_id   BIGINT REFERENCES drive_item (id) ON DELETE CASCADE,
    document_id     BIGINT REFERENCES handover_document (id),
    status          VARCHAR(12) NOT NULL CHECK (status IN ('PENDING', 'RUNNING', 'DONE', 'FAILED', 'UNSUPPORTED')),
    attempts        INT         NOT NULL DEFAULT 0,
    next_attempt_at TIMESTAMPTZ NOT NULL,
    -- 실패 종류만 둔다. 오류 본문이나 비밀값은 넣지 않는다
    last_error_code VARCHAR(30),
    -- 마지막으로 반영한 파일 내용의 해시. 같으면 다시 임베딩하지 않는다
    source_hash     VARCHAR(64),
    -- 마지막으로 반영한 문서의 모듈 형식 버전 (정책 9.5 제4항)
    source_version  INT,
    created_at      TIMESTAMPTZ NOT NULL,
    updated_at      TIMESTAMPTZ NOT NULL,
    CONSTRAINT ck_embedding_job_source CHECK (
        (source_type = 'FILE' AND drive_item_id IS NOT NULL AND document_id IS NULL)
            OR (source_type = 'DOCUMENT' AND drive_item_id IS NULL AND document_id IS NOT NULL))
);

CREATE UNIQUE INDEX uk_embedding_job_item ON embedding_job (drive_item_id) WHERE drive_item_id IS NOT NULL;
CREATE UNIQUE INDEX uk_embedding_job_document ON embedding_job (document_id) WHERE document_id IS NOT NULL;
CREATE INDEX ix_embedding_job_due ON embedding_job (status, next_attempt_at);
CREATE INDEX ix_embedding_job_space ON embedding_job (space_id);

-- 챗봇 대화 기록 (정책 6.3). (스페이스, 사용자)마다 본인만 본다.
-- 담당자가 바뀌면 deleted_at(리셋 시각)을 넣어 화면과 맥락에서 빼고, 90일 뒤 실제로 지운다
CREATE TABLE chat_message
(
    id         BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    space_id   BIGINT      NOT NULL REFERENCES space (id),
    user_id    BIGINT      NOT NULL REFERENCES users (id),
    question   TEXT        NOT NULL,
    answer     TEXT        NOT NULL,
    -- 서버가 검색 메타데이터로 만든 출처 (정책 6.1 제4항)
    sources    JSONB,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    created_by BIGINT,
    updated_by BIGINT,
    deleted_at TIMESTAMPTZ
);

CREATE INDEX ix_chat_message_owner ON chat_message (space_id, user_id, id DESC) WHERE deleted_at IS NULL;
CREATE INDEX ix_chat_message_reset ON chat_message (deleted_at) WHERE deleted_at IS NOT NULL;
CREATE INDEX ix_chat_message_user ON chat_message (user_id);
