# 재구현 ERD

> Flyway 마이그레이션(`src/main/resources/db/migration`)과 같은 내용을 그린다. 마이그레이션을 추가할 때 함께 고친다.
> 모든 테이블은 감사 필드(`created_at`, `updated_at`, `created_by`, `updated_by`)와 `deleted_at`(soft delete)을 가진다. 아래 그림에서는 생략한다.

## S1 회원·인증 (`V2__users.sql`)

```mermaid
erDiagram
    users ||--o{ recovery_code : "복구 코드"

    users {
        bigint id PK
        varchar email "소문자 정규화. 활성 행끼리 유일 (deleted_at IS NULL 부분 인덱스)"
        varchar password_hash "BCrypt ({bcrypt} 접두어)"
        varchar name
        varchar work_phone "선택"
        varchar status "PENDING | ACTIVE"
        varchar role "USER | OPERATOR (V8). 운영자는 운영 전용 계정"
        timestamptz email_verified_at
        varchar totp_secret "AES-GCM 암호문. 등록 시작 시 채움"
        timestamptz totp_enabled_at "확인을 마치면 기록 (= 2단계 인증 켜짐)"
        bigint totp_last_step "마지막으로 쓴 TOTP 구간 (재사용 방지)"
    }

    recovery_code {
        bigint id PK
        bigint user_id FK
        varchar code_hash "SHA-256 16진수"
        timestamptz used_at
    }
```

## S2 그룹·스페이스·권한 (`V3__groups_spaces.sql`)

```mermaid
erDiagram
    users ||--o{ groups : "OWNER"
    groups ||--o{ group_member : "현재 멤버"
    users ||--o{ group_member : ""
    group_member ||--o| groups : "OWNER는 멤버 (id, owner_id) 복합 FK, 커밋 때 검사"
    groups ||--o{ group_member_history : "가입·이탈 이력"
    groups ||--o{ invitation : "초대"
    groups ||--o{ space : ""
    group_member ||--o{ space : "담당자는 멤버 (group_id, assignee_id) 복합 FK"
    space ||--o{ assignment_change : "담당자 변경 이력"
    space ||--o{ space_deletion_request : "삭제 요청"

    groups {
        bigint id PK
        varchar name "1~50자"
        bigint owner_id FK "OWNER 1명 (정책 2.1)"
        timestamptz deleted_at "삭제 시각. 30일 보관 후 영구 삭제"
    }

    group_member {
        bigint group_id PK, FK
        bigint user_id PK, FK
        timestamptz joined_at
    }

    group_member_history {
        bigint id PK
        bigint group_id FK
        bigint user_id FK
        varchar type "JOINED | LEFT | REMOVED"
        bigint actor_id FK
        timestamptz occurred_at
    }

    invitation {
        bigint id PK
        bigint group_id FK
        varchar email "소문자 정규화. (group_id, email) 대기 중 1건 (부분 유니크)"
        bigint inviter_id FK
        varchar status "PENDING | ACCEPTED | DECLINED | CANCELED | REPLACED"
        timestamptz expires_at "7일. 만료는 이 값으로 판단"
        timestamptz responded_at
    }

    space {
        bigint id PK
        bigint group_id FK
        varchar name "1~50자"
        bigint assignee_id "담당자 0..1명"
        timestamptz deleted_at "삭제 시각. 30일 보관 후 영구 삭제"
    }

    assignment_change {
        bigint id PK
        bigint space_id FK
        varchar type "INITIAL | HANDOVER | FORCED | REFILL"
        bigint from_user_id FK
        bigint to_user_id FK
        bigint actor_id FK
        varchar reason "긴급 재지정 사유"
        timestamptz occurred_at
    }

    space_deletion_request {
        bigint id PK
        bigint space_id FK "대기 중 1건 (부분 유니크)"
        bigint requester_id FK
        varchar status "PENDING | APPROVED | REJECTED | WITHDRAWN | INVALIDATED | EXPIRED"
        timestamptz expires_at "7일"
        bigint decided_by FK
        timestamptz decided_at
        varchar reason "거절 사유"
    }
```

- `group_member`는 soft delete하지 않는다. 감사 필드와 `deleted_at`도 없다 (현재 멤버만 둔다).
- `group_member_history`, `assignment_change`는 추가 전용이다. 트리거 `reject_append_only_modification()`이 UPDATE·DELETE·TRUNCATE를 거부하고, 영구 삭제 트랜잭션(`app.purge = 'on'`)에서만 DELETE·TRUNCATE를 허용한다.
  - 이 두 테이블은 감사 필드와 `deleted_at`이 없다(코드 규약의 예외). 행을 바꿀 수 없으니 수정·삭제 정보가 생길 수 없고, 생성 정보는 `actor_id`·`occurred_at`이 담는다 (`DESIGN_REVIEW.md` 6.5).
- 보관 중인 스페이스에서 담당하던 멤버가 그룹을 떠나면 그 스페이스의 `assignee_id`를 비운다 (복합 FK, 정책 2.6 제4항).

## S3 파일·폴더 (`V4__drive.sql`)

```mermaid
erDiagram
    space ||--o{ drive_item : "파일·폴더"
    drive_item ||--o{ drive_item : "하위 항목 (parent_id)"
    drive_item |o--o{ drive_item : "원래 폴더 (original_parent_id, 같은 스페이스, 영구 삭제 시 null)"
    users ||--o{ drive_item : "올린 사람·휴지통으로 옮긴 사람"

    drive_item {
        bigint id PK
        bigint space_id FK "(space_id, parent_id) 복합 FK: 부모는 같은 스페이스"
        bigint parent_id FK "null = 최상위. 휴지통 항목은 null(트리에서 뗌)"
        varchar type "FILE | FOLDER. 부모는 폴더만 (트리거)"
        varchar name "NFC, 1~255자"
        text name_key "NFC + 소문자. (space_id, parent_id, name_key) 부분 유니크(휴지통 제외, NULLS NOT DISTINCT)"
        int depth "최상위 1, 폴더는 10까지"
        bigint size "파일만"
        varchar content_type "현재 확장자 기준"
        varchar detected_type "업로드 때 내용으로 판별 (Tika)"
        boolean inline_viewable "바로 열기 가능 (확장자와 실제 형식 일치, PDF·이미지)"
        varchar storage_key UK "spaces/{spaceId}/files/{uuid}"
        bigint uploader_id FK
        timestamptz trashed_at "직접 휴지통으로 옮긴 항목에만"
        bigint trashed_by FK
        bigint original_parent_id FK "복구할 폴더. (space_id, original_parent_id) 복합 FK, 영구 삭제되면 null. 부분 인덱스"
    }

    storage_deletion {
        bigint id PK
        varchar storage_key "객체 하나 (둘 중 하나)"
        varchar key_prefix "스페이스 영구 삭제: spaces/{spaceId}/"
        timestamptz created_at
        int attempts
        varchar last_error
    }
```

- 휴지통 표시(`trashed_at`)는 직접 지운 항목에만 하고, 그 항목을 트리에서 떼어 `parent_id`를 비운다. 하위 항목은 그 항목 아래에 그대로 있어 함께 휴지통에 있는 것이 된다. 떼어 두므로 원래 폴더를 옮기거나 영구 삭제해도 따로 지운 항목은 영향을 받지 않는다 (`DESIGN_REVIEW.md` 6.8).
- `storage_deletion`은 작업 대기열이다. 감사 필드와 `deleted_at`이 없고, 객체 삭제가 끝나면 행을 지운다 (AGENTS.md 엔티티 예외).
- 영구 삭제 작업(S2)은 스페이스를 지울 때 `drive_item`을 함께 지우고 키 접두어를 대기열에 넣는다. 올린 파일이 남아 있는 탈퇴자의 이름은 지우지 않는다 (정책 7.9).
- 보관 중인 그룹의 멤버가 탈퇴하면 그 그룹의 멤버 행도 지우고 스페이스 담당을 비운다. 복구된 그룹에 탈퇴자가 다시 나오지 않게 하려는 것이다. 그 그룹의 OWNER인 경우는 OWNER 복합 FK 때문에 멤버 행을 그대로 두며, 그 그룹은 복구하지 않는다 (정책 2.6 제5항).

### DB 밖에 두는 상태 (Redis)
| 키 | 내용 | 수명 |
|---|---|---|
| `spring:session:*` | 로그인 세션 (Spring Session). 사용자 id로 색인 | 미사용 14일. 절대 수명 30일은 애플리케이션이 확인 |
| `auth:ott:{용도}:{토큰 해시}` | 메일 링크 토큰 → 사용자 id, 만료 시각 | 이메일 인증 24시간, 비밀번호 재설정 30분 |
| `auth:login-failures:{사용자 id}` | 연속 실패 횟수 | 1일 |
| `auth:login-lock:{사용자 id}` | 잠금 해제 시각 | 15분 |

## S4 인수인계서 (`V5__handover_documents.sql`)

```mermaid
erDiagram
    space ||--o{ handover_document : "문서 (작성 중은 스페이스당 하나)"
    users ||--o{ handover_document : "작성자"
    handover_document ||--o{ handover_document_attachment : "첨부 (ON DELETE CASCADE)"
    handover_document ||--o{ handover_document_exclusion : "제외 표시 (ON DELETE CASCADE)"
    drive_item ||--o{ handover_document_attachment : "첨부한 파일·폴더 (영구 삭제 시 함께 삭제)"
    drive_item ||--o{ handover_document_exclusion : "제외한 파일 (영구 삭제 시 함께 삭제)"
    users ||--o{ handover_document_exclusion : "표시한 사람"

    handover_document {
        bigint id PK
        bigint space_id FK "(space_id) 부분 유니크: status = DRAFT AND deleted_at IS NULL"
        bigint author_id FK
        varchar title "1~100자"
        jsonb content "모듈 배열 [{id, type, data}]. data에는 채운 항목만"
        int schema_version "모듈 형식 버전"
        bigint version "저장마다 +1 (낙관적 잠금)"
        varchar status "DRAFT | FROZEN"
        jsonb snapshot "고정 시점의 내용과 파일 정보 (FROZEN만)"
        timestamptz frozen_at
        varchar frozen_reason "HANDOVER_COMPLETED | FORCED_REASSIGNMENT"
        bigint handover_id FK "인계 완료로 고정한 인계 (S5에서 FK 추가)"
    }

    handover_document_attachment {
        bigint document_id PK, FK
        uuid module_id PK "content 안의 모듈 id"
        bigint item_id PK, FK
        int position "모듈 안의 첨부 순서"
    }

    handover_document_exclusion {
        bigint document_id PK, FK
        bigint item_id PK, FK "파일만"
        varchar reason "1~500자"
        bigint marked_by FK
        timestamptz marked_at
    }
```

- 연결 테이블 두 개는 저장할 때 본문과 같게 다시 쓰며 행을 실제로 지운다. 감사 필드와 `deleted_at`이 없다 (AGENTS.md 엔티티 예외).
- 고정할 때 첨부·제외 정보를 `snapshot`으로 옮기고 연결 행을 지운다. 고정 문서는 이후 파일 변화와 무관하다 (정책 9.5).
- 휴지통에 간 항목의 연결은 남기고 조회에서 `trashed`로 표시한다. 영구 삭제하면 FK `ON DELETE CASCADE`로 연결도 사라진다 (정책 9.3 제5항).
- 영구 삭제 작업(S2)은 스페이스를 지울 때 `handover_document`를 `drive_item`보다 먼저 지운다.

## S5 인계 (`V6__handovers.sql`)

```mermaid
erDiagram
    space ||--o{ handover : "인계 (서명 단계는 스페이스당 하나)"
    groups ||--o{ handover : ""
    users ||--o{ handover : "인계자·인수자·관리자 서명자·취소자"
    group_member |o--o{ handover : "진행 중 인수자는 멤버 (group_id, ongoing_receiver_id) 복합 FK"
    handover |o--o{ handover_document : "인계 완료로 고정한 문서"

    handover {
        bigint id PK
        bigint space_id FK "(space_id) 부분 유니크: 서명 단계 AND deleted_at IS NULL"
        bigint group_id FK
        bigint assignor_id FK "시작할 때의 담당자"
        bigint receiver_id FK
        bigint ongoing_receiver_id FK "서명 단계면 receiver_id, 끝나면 NULL"
        varchar status "ASSIGNOR_TURN | RECEIVER_TURN | ADMIN_TURN | COMPLETED | CANCELED"
        jsonb snapshot "시작 시점의 인수인계서 (고정 문서와 같은 형식)"
        timestamptz started_at
        timestamptz expires_at "시작 + 기한. 서명해도 늘지 않는다"
        timestamptz assignor_signed_at
        timestamptz receiver_signed_at
        timestamptz admin_signed_at
        bigint admin_signer_id FK "관리자 차례에 실제로 서명한 OWNER"
        timestamptz ended_at "완료·취소 시각. 기한 만료는 expires_at"
        varchar cancel_reason "REJECTED | FORCED_REASSIGNMENT | EXPIRED"
        bigint canceled_by FK "거부자나 긴급 재지정한 OWNER. 기한 만료는 NULL"
        varchar rejection_reason "1~500자 (거부만)"
    }
```

- "진행 중"은 서명 단계이고 `now < expires_at`인 것이다. 만료는 읽을 때 판정하고, 매시 정리 작업과 그 행을 건드리는 쓰기(다시 시작, 긴급 재지정, 이탈·제거·탈퇴)가 `CANCELED`(`EXPIRED`, `ended_at = expires_at`)로 정리한다 (정책 5.5, `DESIGN_REVIEW.md` 6.12).
- CHECK 제약이 상태와 열의 짝을 지킨다: 서명 단계면 `ongoing_receiver_id = receiver_id`이고 `ended_at`·`cancel_reason`이 없다. 완료면 `ended_at`·`admin_signer_id`가 있다. 취소면 `ended_at`·`cancel_reason`이 있고, 거부 사유는 거부일 때만 둔다.
- 완료·취소된 기록은 고치거나 지우지 않는다. 영구 삭제 작업은 스페이스를 지울 때 `handover_document` 다음, `space` 전에 `handover`를 지운다 (정책 5.6 제3항).

## S6 챗봇 (`V7__chat.sql`)

```mermaid
erDiagram
    space ||--o{ knowledge_chunk : "스페이스 안에서만 검색한다"
    drive_item ||--o{ knowledge_chunk : "파일 조각 (ON DELETE CASCADE)"
    handover_document ||--o{ knowledge_chunk : "모듈 조각"
    space ||--o{ embedding_job : ""
    drive_item |o--o| embedding_job : "파일마다 한 행 (ON DELETE CASCADE)"
    handover_document |o--o| embedding_job : "문서마다 한 행"
    space ||--o{ chat_message : ""
    users ||--o{ chat_message : "본인 대화만 본다"

    knowledge_chunk {
        bigint id PK
        bigint space_id FK
        varchar source_type "FILE | DOCUMENT"
        bigint drive_item_id FK "파일 조각만"
        bigint document_id FK "문서 조각만"
        uuid module_id "문서 조각만. content 안의 모듈 id"
        int chunk_index "자료(문서는 모듈) 안의 순서"
        text content
        varchar content_hash "파일은 조각, 문서는 모듈 텍스트의 해시"
        vector embedding "1024차원, HNSW(cosine) 색인"
        int page "파일 쪽 번호. 모르면 NULL"
        timestamptz created_at
    }

    embedding_job {
        bigint id PK
        bigint space_id FK
        varchar source_type "FILE | DOCUMENT"
        bigint drive_item_id FK "부분 유니크"
        bigint document_id FK "부분 유니크"
        varchar status "PENDING | RUNNING | DONE | FAILED | UNSUPPORTED"
        int attempts
        timestamptz next_attempt_at "백오프로 다음 시도 시각"
        varchar last_error_code "실패 종류만"
        varchar source_hash "마지막으로 반영한 내용의 해시"
        int source_version "마지막으로 반영한 모듈 형식 버전"
        timestamptz created_at
        timestamptz updated_at
    }

    chat_message {
        bigint id PK
        bigint space_id FK
        bigint user_id FK
        text question
        text answer
        jsonb sources "서버가 검색 메타데이터로 만든 출처"
        timestamptz created_at
        timestamptz updated_at
        bigint created_by
        bigint updated_by
        timestamptz deleted_at "리셋 시각. 90일 뒤 실제로 지운다"
    }
```

- `knowledge_chunk`는 원본 자료에서 다시 만들 수 있는 파생 데이터라 행을 실제로 지우고 감사 필드가 없다. `embedding_job`은 작업 대기열(아웃박스)이다 (AGENTS.md 엔티티 예외).
- 업무 트랜잭션이 커밋 직전에 할 일 행을 `PENDING`으로 쓰고, 처리기가 커밋 뒤 트랜잭션 밖에서 추출·임베딩한 다음 짧은 트랜잭션에서 조각을 바꾼다 (정책 6.2).
- 검색은 `WHERE space_id`와 참고 범위(살아 있는 파일, 작성 중 문서와 마지막 고정 문서)로 먼저 거른 뒤 거리순으로 정렬한다. 다른 스페이스의 조각은 색인과 관계없이 SQL 조건으로 빠진다.
- 영구 삭제 작업은 스페이스를 지울 때 파일·문서 행보다 먼저 세 테이블을 지운다. 리셋된 대화 기록은 90일 뒤 같은 작업이 지운다 (정책 6.3).

## S8-a 운영자 (`V8__operators.sql`)

```mermaid
erDiagram
    users ||--o{ operation_log : "운영자"

    operation_log {
        bigint id PK
        bigint operator_id FK "작업한 운영자"
        varchar action "OPERATOR_BOOTSTRAPPED | OPERATOR_ADDED (S8-b가 늘린다)"
        varchar target_type "USER | GROUP | SPACE | HANDOVER"
        bigint target_id "FK 없음. 대상을 영구 삭제해도 남는다"
        varchar reason "공백만 있을 수 없음 (CHECK)"
        timestamptz occurred_at
    }
```

- `users.role`은 `USER`(기본)와 `OPERATOR`다. 운영자 계정은 마이그레이션에 넣지 않고 첫 실행 때 환경변수로 만든다 (정책 10.1).
- `operation_log`는 추가 전용이라 감사 필드와 `deleted_at`이 없다. S2의 트리거 함수 `reject_append_only_modification()`이 UPDATE를 언제나 거부하고, DELETE·TRUNCATE는 영구 삭제 트랜잭션(`app.purge = 'on'`)에서만 허용한다.
- 대상(`target_type`, `target_id`)에는 FK를 걸지 않는다. 그룹·스페이스를 영구 삭제해도 운영 기록은 남고, 기록한 때부터 1년이 지나면 영구 삭제 작업이 지운다 (정책 10.4).

## S7-b 알림 (`V9__notifications.sql`)

```mermaid
erDiagram
    users ||--o{ notification : "받는 사람"
    users ||--o{ notification : "행위자"
    groups |o--o{ notification : "대상 그룹"
    space |o--o{ notification : "대상 스페이스"
    handover |o--o{ notification : "대상 인계"
    invitation |o--o{ notification : "대상 초대"
    notification ||--o| notification_mail : "메일 할 일"

    users {
        boolean notification_mail_enabled "기본 true"
    }
    handover {
        timestamptz expiry_reminded_at "만료 임박 알림을 만든 시각"
    }
    notification {
        bigint id PK
        bigint recipient_id FK
        varchar type
        bigint actor_id FK "없을 수 있음"
        bigint group_id FK
        bigint space_id FK
        bigint handover_id FK
        bigint invitation_id FK
        varchar target_type "GROUP SPACE HANDOVER INVITATION, 없을 수 있음"
        timestamptz read_at
        timestamptz created_at
    }
    notification_mail {
        bigint id PK
        bigint notification_id FK "UNIQUE, ON DELETE CASCADE"
        varchar status "PENDING RUNNING FAILED"
        int attempts
        timestamptz next_attempt_at
        varchar last_error_code
        timestamptz created_at
        timestamptz updated_at
    }
```

- `notification`, `notification_mail`은 감사 필드와 `deleted_at`이 없다. 보관 기간(90일)이 지나거나 받는 사람이 탈퇴하면 실제로 지우는 일시적 안내와 메일 작업 대기열이다(`AGENTS.md` 엔티티 예외).
- 알림 문구는 저장하지 않고 읽을 때 지금 이름으로 만든다. 삭제된 대상이나 그룹을 떠난 사람의 알림은 가린다(정책 11.2 제4항).
- 대상 id는 계층 CHECK로 묶는다(인계 ⇒ 스페이스·그룹, 스페이스·초대 ⇒ 그룹). 영구 삭제가 그룹·스페이스 id만으로 알림을 찾는다.
- `notification_mail.notification_id`만 `ON DELETE CASCADE`다. 메일 할 일은 알림의 부속이라 알림과 함께 지운다.
- `users.notification_mail_enabled`(기본 `true`), `handover.expiry_reminded_at`(만료 임박 알림을 한 번만 만들기 위한 표시), 삭제 요청 만료 색인 `ix_space_deletion_request_expiry`도 V9가 더한다.

## S8-b2 운영 변경 (`V10__operator_actions.sql`)

```mermaid
erDiagram
    users {
        timestamptz suspended_at "정지 시각, 없을 수 있음. status = ACTIVE일 때만 (CHECK)"
    }
    handover {
        varchar cancel_reason "REJECTED FORCED_REASSIGNMENT EXPIRED OPERATOR_CANCELLED"
    }
```

- `users.suspended_at`: 정지(정책 10.7). `status`(`PENDING`/`ACTIVE`)와 다른 축이라 열로 둔다. `ck_users_suspended_active`가 인증 대기 계정의 정지를 막는다.
- `handover.cancel_reason`: V6에서 이름 없이 열에 붙었던 CHECK를 지우고 `ck_handover_cancel_reason`으로 다시 만들며 `OPERATOR_CANCELLED`를 더한다. `ck_handover_rejection`(거부만 사유 문장)은 그대로다.
- `operation_log.action`: `GROUP_RESTORED`, `SPACE_RESTORED`, `HANDOVER_CANCELLED`, `ASSIGNEE_CHANGED`, `TWO_FACTOR_RESET`, `USER_SUSPENDED`, `USER_UNSUSPENDED`를 더한다.
- `notification.type`: `GROUP_RESTORED`, `SPACE_RESTORED`, `ASSIGNEE_CHANGED_BY_OPERATOR`, `ASSIGNEE_SUSPENDED`를 더한다(메일 없음).
