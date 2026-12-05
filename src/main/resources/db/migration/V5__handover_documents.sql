-- S4 인수인계서 (정책 제9장, DESIGN_REVIEW.md 6.11)

-- 스페이스마다 담당자가 작성하는 문서. 담당자가 바뀌면 고정(FROZEN)되고 새 담당자는 새 문서를 쓴다 (정책 9.1, 9.5)
CREATE TABLE handover_document
(
    id             BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    space_id       BIGINT       NOT NULL REFERENCES space (id),
    author_id      BIGINT       NOT NULL REFERENCES users (id),
    title          VARCHAR(100) NOT NULL,
    -- 모듈 목록 [{id, type, data}]. data에는 채운 항목만 둔다. 첨부와 제외 표시는 아래 연결 테이블에 둔다
    content        JSONB        NOT NULL,
    -- 모듈 형식의 버전. 형식을 바꾸면 새 형식으로 옮긴다 (정책 9.5 제4항)
    schema_version INT          NOT NULL,
    -- 저장할 때마다 1씩 오른다. 낡은 화면의 저장을 막는다 (낙관적 잠금)
    version        BIGINT       NOT NULL DEFAULT 0,
    status         VARCHAR(10)  NOT NULL CHECK (status IN ('DRAFT', 'FROZEN')),
    -- 고정 시점의 내용과 파일 정보 (정책 9.5 제2항)
    snapshot       JSONB,
    frozen_at      TIMESTAMPTZ,
    frozen_reason  VARCHAR(30) CHECK (frozen_reason IN ('HANDOVER_COMPLETED', 'FORCED_REASSIGNMENT')),
    -- 인계 완료로 고정했을 때 그 인계. FK는 인계 테이블과 함께 S5에서 단다
    handover_id    BIGINT,
    created_at     TIMESTAMPTZ  NOT NULL,
    updated_at     TIMESTAMPTZ  NOT NULL,
    created_by     BIGINT,
    updated_by     BIGINT,
    deleted_at     TIMESTAMPTZ,
    CONSTRAINT ck_handover_document_frozen CHECK (
        (status = 'DRAFT' AND snapshot IS NULL AND frozen_at IS NULL AND frozen_reason IS NULL AND handover_id IS NULL)
            OR (status = 'FROZEN' AND snapshot IS NOT NULL AND frozen_at IS NOT NULL AND frozen_reason IS NOT NULL)),
    CONSTRAINT ck_handover_document_handover CHECK (handover_id IS NULL OR frozen_reason = 'HANDOVER_COMPLETED')
);

-- 스페이스마다 작성 중 문서는 하나다 (정책 9.1 제1항). 동시 생성은 스페이스 행 잠금으로 줄을 세우고, 이 인덱스가 마지막으로 막는다
CREATE UNIQUE INDEX uk_handover_document_draft ON handover_document (space_id)
    WHERE status = 'DRAFT' AND deleted_at IS NULL;
-- 고정 문서 목록은 최신순으로 본다
CREATE INDEX ix_handover_document_space ON handover_document (space_id, frozen_at DESC);
CREATE INDEX ix_handover_document_author ON handover_document (author_id);

-- 모듈에 첨부한 파일·폴더 (정책 9.3 제1항). 문서를 저장할 때 본문과 같게 맞추고 행을 실제로 지운다.
-- 영구 삭제한 항목의 첨부는 함께 지워진다 (정책 9.3 제5항)
CREATE TABLE handover_document_attachment
(
    document_id BIGINT NOT NULL REFERENCES handover_document (id) ON DELETE CASCADE,
    module_id   UUID   NOT NULL,
    item_id     BIGINT NOT NULL REFERENCES drive_item (id) ON DELETE CASCADE,
    -- 모듈 안에서 첨부한 순서. 응답과 스냅샷은 이 순서를 따른다
    position    INT    NOT NULL,
    PRIMARY KEY (document_id, module_id, item_id)
);

CREATE INDEX ix_handover_document_attachment_item ON handover_document_attachment (item_id);

-- 설명할 필요가 없는 파일의 제외 표시 (정책 9.3 제3항). 영구 삭제한 파일의 제외 표시는 함께 지워진다
CREATE TABLE handover_document_exclusion
(
    document_id BIGINT       NOT NULL REFERENCES handover_document (id) ON DELETE CASCADE,
    item_id     BIGINT       NOT NULL REFERENCES drive_item (id) ON DELETE CASCADE,
    reason      VARCHAR(500) NOT NULL,
    marked_by   BIGINT       NOT NULL REFERENCES users (id),
    marked_at   TIMESTAMPTZ  NOT NULL,
    PRIMARY KEY (document_id, item_id)
);

CREATE INDEX ix_handover_document_exclusion_item ON handover_document_exclusion (item_id);
CREATE INDEX ix_handover_document_exclusion_marked_by ON handover_document_exclusion (marked_by);
