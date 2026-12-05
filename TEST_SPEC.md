# 인계점 테스트 명세

> 용도: Thymeleaf 화면을 대체하는 **동작 계약**. 재구현 백엔드의 자동 테스트 목록이자, AI가 프론트엔드를 생성할 때 참고하는 기능 명세로 쓴다.
> 기준: 현행 코드의 **의도된 동작**을 기술한다. 현행 코드와 결과가 다른 케이스는 `⚠️ as-is:`로 현재 동작을 함께 적는다.
> 재설계 결정에 따라 바뀔 수 있는 케이스는 `🔁 D-n` (관련 [`DESIGN_REVIEW.md`](./DESIGN_REVIEW.md) 체크리스트 번호)으로 표시한다.
> URL은 현행 기준이다. 재설계에서 경로가 바뀌어도 시나리오는 그대로 유지한다.
> 확정된 규칙은 [`정책.md`](./정책.md)를 따른다. 결정이 반영된 케이스에는 `🔁` 표시를 지웠다.

## 0. 공통 픽스처

| 이름 | 설명 |
|---|---|
| `alice` | 그룹 G의 생성자이자 **OWNER**(관리자) |
| `bob` | G 멤버. 스페이스 S의 현재 **담당자** (인계자) |
| `carol` | G 멤버. 인수자 후보 |
| `dave` | G 멤버. S와는 무관 (같은 그룹의 제3자) |
| `mallory` | G에 속하지 않은 가입 사용자 (그룹 밖 제3자) |
| `anon` | 비로그인 |
| `G` / `S` | `alice`가 그룹 G와 스페이스 S를 생성한다. bob, carol, dave를 G에 초대하고 각자 수락한다(초대 자체를 검증하지 않는 테스트에서는 DB에 직접 넣어도 된다). S의 첫 담당자로 bob을 지정한다 |
| 레벨 | **U** 도메인·서비스 단위 테스트 / **I** 통합 테스트(DB 포함) / **A** API 테스트(MockMvc, 인가·직렬화) |

공통 응답 규약: 성공 2xx (생성은 201). 실패 시 RFC 9457 `ProblemDetail` + 도메인 오류 코드(`code`). 아래 케이스의 오류 메시지는 `detail`에 들어간다. 원본의 실패 응답은 `{"message": "..."}`였다.

---

## 1. 인증 (AUTH)

> 기준: [`정책.md`](./정책.md) 제7장. 인증은 서버 세션(쿠키)으로 한다. 메일은 GreenMail로, 시간은 주입한 `Clock`으로 검증한다.
> 원본의 JWT 관련 케이스(AT·RT 혼용, 재발급)는 세션 방식으로 바뀌면서 없어졌다.
> 경계값과 실패 경로를 포함한 세부 케이스(AUTH-01b, TOTP-U1 등)와 테스트 클래스 대응은 이슈 [#5](https://github.com/Sanggeun-Cho/reCapstone/issues/5)의 테스트 명세에 있다.

### 1.1 가입과 이메일 인증
| ID | 레벨 | 전제 | 행위 | 기대 결과 |
|---|---|---|---|---|
| AUTH-01 | A | – | 가입 `{email, password, name, workPhone?}` | 201. 계정은 인증 대기 상태. DB의 비밀번호는 BCrypt 해시. 인증 메일 1통 발송(커밋 후) |
| AUTH-02 | A | 활성 계정 `e1` 존재 | 같은 이메일로 가입 | 409 `EMAIL_DUPLICATED` (⚠️ as-is: username·email 이중 식별자, 오류 형식이 일관되지 않음) |
| AUTH-03 | A | – | 이메일 형식 오류 / 비밀번호 7자·65자 / 이름 공백 | 400 |
| AUTH-04 | I | 인증 대기 계정 `e2` (24시간 이내) | 같은 이메일로 가입 | 409 `EMAIL_PENDING_VERIFICATION` (재발송 안내) |
| AUTH-05 | I | 인증 대기 계정 `e2` (24시간 경과) | 같은 이메일로 가입 | 201. 새 인증 대기 계정 |
| AUTH-06 | A | 인증 메일 수신 | 링크의 토큰으로 인증 | 200, 계정 활성. 같은 토큰 재사용 400, 만료 토큰 400 |
| AUTH-07 | A | 인증 대기 | 인증 메일 재발송 | 202. 이전 토큰은 무효 |
| AUTH-08 | A | 인증 대기 | 로그인 | 403 `EMAIL_NOT_VERIFIED` |

### 1.2 로그인과 잠금
| ID | 레벨 | 전제 | 행위 | 기대 결과 |
|---|---|---|---|---|
| AUTH-10 | A | bob (2단계 인증 꺼짐) | 올바른 이메일·비밀번호로 로그인 | 200, 사용자 요약. 세션 쿠키는 `HttpOnly; Secure; SameSite`. 로그인 전 세션 ID와 다름(세션 고정 방지) |
| AUTH-11 | A | – | 틀린 비밀번호 / 없는 이메일로 로그인 | 둘 다 401, 같은 코드와 메시지 |
| AUTH-12 | I | – | 5회 연속 실패 | 5번째부터 423 `ACCOUNT_LOCKED`(해제 시각 포함). 잠긴 동안 올바른 비밀번호도 423 |
| AUTH-13 | I | 잠금 | 15분 경과 후 로그인 | 성공. 실패 횟수 초기화 |
| AUTH-14 | I | 4회 실패 | 로그인 성공 후 다시 1회 실패 | 잠기지 않음 (성공 시 초기화) |
| AUTH-15 | A | 세션 없음 | 보호된 API 호출 | 401 `UNAUTHENTICATED` |
| AUTH-16 | A | 탈퇴한 사용자 | 로그인 | 401 (⚠️ as-is: 로그인 성공) |
| AUTH-17 | A | 로그인 상태 | CSRF 토큰 없이 상태 변경 요청 | 403 |

### 1.3 2단계 인증 (TOTP)
| ID | 레벨 | 전제 | 행위 | 기대 결과 |
|---|---|---|---|---|
| AUTH-20 | A | bob | 2단계 인증 등록 시작 | 비밀키와 등록용 URI 발급. 아직 꺼짐 |
| AUTH-21 | A | 등록 시작 | 올바른 코드로 확인 | 켜짐. 복구 코드 10개 응답(이후 다시 조회 불가) |
| AUTH-22 | A | 2단계 인증 켜짐 | 비밀번호만 맞게 로그인 | 200 `{mfaRequired: true}`. 이 상태로 보호된 API 호출 시 401 |
| AUTH-23 | A | AUTH-22 이후 | 올바른 코드 입력 | 로그인 완료 |
| AUTH-24 | U | AUTH-22 이후 | 틀린 코드 / 이미 쓴 코드 / 5분 경과 후 입력 | 각각 실패. 틀린 코드는 잠금 실패 횟수에 포함 |
| AUTH-25 | A | AUTH-22 이후 | 복구 코드로 입력 | 로그인 완료. 같은 복구 코드 재사용 시 실패 |
| AUTH-26 | A | 2단계 인증 켜짐 | 복구 코드 재발급 | 새 10개 발급, 이전 코드는 모두 무효 |
| AUTH-27 | A | 2단계 인증 켜짐 | 비밀번호와 코드로 끄기 / 둘 중 하나 틀림 | 꺼짐 / 400 `REAUTH_FAILED`, 상태 유지 |
| AUTH-28 | I | 2단계 인증 켜짐 | DB 조회 | TOTP 비밀키는 평문이 아님(복호화하면 원래 값). 복구 코드는 해시만 저장 |

### 1.4 세션과 기기
| ID | 레벨 | 전제 | 행위 | 기대 결과 |
|---|---|---|---|---|
| AUTH-30 | A | bob이 두 기기에서 로그인 | 두 세션으로 각각 API 호출 | 둘 다 성공 (⚠️ as-is: 다시 로그인하면 기존 RT 폐기) |
| AUTH-31 | A | 두 세션 | 기기 목록 조회 | `[{id, device, createdAt, lastUsedAt, current}]`. IP 없음. 다른 사용자의 세션은 보이지 않음 |
| AUTH-32 | A | 두 세션 | 다른 기기 세션을 종료 | 204. 그 세션의 다음 요청은 401 |
| AUTH-33 | A | – | 다른 사용자의 세션 id로 종료 요청 | 404 |
| AUTH-34 | A | 세 세션 | 현재 기기를 뺀 나머지 전체 종료 | 현재 세션만 유효 |
| AUTH-35 | A | 로그인 상태 | 로그아웃 | 204. 같은 쿠키로 요청 시 401 (⚠️ as-is: 로그아웃 API 없음) |
| AUTH-36 | I | 로그인 | 14일 동안 요청 없음 | 세션 만료 |
| AUTH-37 | I | 로그인 | 매일 사용, 로그인 후 30일 경과 | 세션 만료 (절대 수명) |

### 1.5 비밀번호 재설정
| ID | 레벨 | 전제 | 행위 | 기대 결과 |
|---|---|---|---|---|
| AUTH-40 | A | – | 가입된 이메일 / 없는 이메일로 재설정 요청 | 둘 다 202, 같은 응답. 메일은 가입된 이메일에만 발송 |
| AUTH-41 | A | 재설정 메일 수신, bob 세션 2개, 잠금 상태 | 새 비밀번호로 재설정 | 204. 모든 세션 401. 잠금 해제. 새 비밀번호로 로그인 성공 |
| AUTH-42 | A | 재설정 완료 | 같은 토큰 재사용 / 30분 지난 토큰 | 400 |
| AUTH-43 | I | 2단계 인증 켜짐 | 비밀번호 재설정 | 2단계 인증은 그대로 켜져 있음 |

## 2. 인가 매트릭스 (AUTHZ)

> 재설계의 핵심 테스트 묶음이며, [`정책.md`](./정책.md) 4.2 권한표를 그대로 옮긴 것이다. 각 칸은 기대 상태 코드이고, 현행과 다른 칸은 ⚠️로 표시한다.
> 평가 시점: **carol 열은 인계 진행 중(인수자)** 기준이다. 나머지 열은 평상시(인계 없음) 기준이다.
> 인계 진행 중의 쓰기 잠금(409)은 HO-30~34에서 따로 검증한다.
> 그룹·스페이스와 스페이스 안의 파일·문서·인계·챗봇 행: 볼 수 없는 대상(속하지 않은 그룹, 관계없는 스페이스와 그 안의 자료)은 404, 볼 수 있지만 권한이 없는 행위는 403이다 ([`정책.md`](./정책.md) 4.3 제5항). 회원정보 행은 그룹·스페이스가 대상이 아니므로 403을 유지한다.

| 기능 | anon | mallory(그룹 밖) | dave(같은 그룹, 무관) | carol(인수자) | bob(담당자) | alice(OWNER) |
|---|---|---|---|---|---|---|
| 스페이스 상세 조회 | 401 ⚠️(200) | 404 ⚠️(200) | 404 | 200 | 200 | 200 |
| 스페이스 생성 | 401 | 404 ⚠️(200) | 403 | 403 | 403 ⚠️(200) | 200 |
| 스페이스 이름 변경 | 401 | 404 ⚠️(200) | 404 | 403 | 403 ⚠️(200) | 200 |
| 스페이스 삭제 요청·승인 (본인 재확인, 양쪽 동의) | 401 | 404 | 404 | 403 | 200 | 200 |
| 첫 담당자 지정 (담당자 없는 스페이스) | 401 | 404 | 404 | – | – | 200 |
| 긴급 담당자 재지정 (사유 필수) | 401 | 404 | 404 | 403 | 403 | 200 |
| 그룹명 수정·삭제, OWNER 양도 | 401 | 404 | 403 | 403 | 403 | 200 |
| 그룹 멤버 초대·초대 취소·제거, 멤버 이력 조회 | 401 | 404 | 403 | 403 | 403 | 200 |
| 그룹 상세·멤버 목록 조회 | 401 | 404 | 200 | 200 | 200 | 200 |
| 파일 목록 조회 | 401 | 404 | 404 | 200 | 200 | 200 |
| 파일 업로드·폴더 생성 | 401 | 404 | 404 | 403 | 200 | 403 |
| 파일 내려받기 주소 발급 (id) | 401 ⚠️(200) | 404 ⚠️(200) | 404 | 200 | 200 | 200 |
| 파일·폴더 이름 변경, 이동, 삭제 | 401 ⚠️(200) | 404 ⚠️(200) | 404 | 403 | 200 | 403 |
| 휴지통 조회·복구·영구 삭제·비우기 | 401 | 404 | 404 | 403 | 200 | 403 |
| 인수인계서 상세 조회 (id) | 401 | 404 ⚠️(200) | 404 | 200 | 200 | 200 |
| 인수인계서 작성·수정 | 401 | 404 | 404 | 403 | 200 | 403 |
| 인계 시작 | 401 | 404 | 404 | – | 200 | 403 ⚠️(200) |
| 서명 (자기 차례) | 401 | 404 | 404 | 200 | 200 | 200 |
| 서명 거부 (자기 차례, 사유 필수, 인계 취소) | 401 | 404 ⚠️(200) | 404 | 200 | 200 | 200 |
| 챗봇 질문·기록 조회 | 401 | 404 | 404 | 🔁 D-7 ⚠️(400) | 200 | 🔁 D-7 ⚠️(400) |
| 타인 회원정보 조회 | 401 | 403 ⚠️(200) | 403 | – | – | – |
| 타인 회원정보 수정·탈퇴 | 401 | 403 ⚠️(200) | 403 | – | – | – |

다음 API는 재구현에서 **만들지 않는다.** 존재하지 않음을 OpenAPI 스펙에서 확인한다.
- 멤버십 직접 생성·수정 API: 현행에서는 anon과 mallory도 200 ⚠️. 유스케이스 API로 대체한다.
- 서명 단계 강제 변경 API: 현행에서는 누구나 200 ⚠️.
- 권한(RBAC) 부여 API: 현행에서는 anon도 200 ⚠️. RBAC 테이블은 만들지 않는다 (`DESIGN_REVIEW.md` 6.5).
- 그룹 멤버 직접 추가 API: 가입은 초대 수락으로만 한다 (정책 2.4).
- 그룹·스페이스 복구 API: 복구는 운영자가 처리한다 (정책 2.6).

## 3. 그룹 · 스페이스 (GRP / INV / SPC / SDEL / PURGE)

> 기준: [`정책.md`](./정책.md) 제2장, 제3장, 4.3. 경계값과 실패 경로를 포함한 세부 케이스와 테스트 클래스 대응은 이슈 [#8](https://github.com/Sanggeun-Cho/reCapstone/issues/8)의 테스트 명세에 있다.
> "진행 중 인계"가 전제인 케이스(GRP-06, GRP-11a, SPC-02, SPC-13, SDEL-13·14)는 S2에서 확장 지점만 만들고, S5에서 실제 인계로 검증한다.

### 3.1 그룹 (GRP)
| ID | 레벨 | 전제 | 행위 | 기대 결과 |
|---|---|---|---|---|
| GRP-01 | I | alice 로그인 | 그룹 생성 `{name}` | 201. owner=alice, created_by=alice, alice는 G 멤버, `group_member_history`에 JOINED 1건. 스페이스 없음 (⚠️ as-is: 그룹과 스페이스 1개 이상을 한 번에 생성) |
| GRP-02 | A | – | 이름이 공백이거나 길이 초과 | 400 |
| GRP-04 | – | (삭제) | – | 그룹을 단독으로 만들므로 "스페이스 생성 중 일부 실패" 롤백 케이스가 없어짐 |
| GRP-05 | I | G에 스페이스 2개, 대기 중인 초대 1건 | alice가 그룹 이름 입력과 본인 재확인 후 삭제 | 204. 그룹 행에만 `deleted_at`. 이후 G와 그 스페이스는 모든 사용자에게 404이고 목록에서 사라짐. 대기 중인 초대는 수락할 수 없음 |
| GRP-05a | A | – | 그룹 이름 불일치 / 재확인 없음·틀림 | 400 `GROUP_NAME_MISMATCH` / 400 `REAUTH_FAILED`. 삭제되지 않음 |
| GRP-06 | I | G의 스페이스 하나가 인계 진행 중 | 그룹 삭제 | 409 `HANDOVER_IN_PROGRESS`, 변화 없음 (S5) |
| GRP-07 | A | alice는 G의 OWNER, dave는 G의 멤버 | 내 그룹 목록 (커서) | 각자 멤버인 그룹만, OWNER 여부 표시. 커서 기준 정렬·개수 정확. 삭제된 그룹 제외 (⚠️ as-is: OWNER인 그룹만) |
| GRP-08 | I | alice가 OWNER | 본인 재확인 후 dave에게 양도 | owner=dave, created_by=alice 그대로. alice는 멤버로 남고, 이후 alice의 그룹 관리 요청은 403 |
| GRP-09 | I | – | G 멤버가 아닌 mallory에게 양도 | 400 `NOT_GROUP_MEMBER` |
| GRP-10 | I | – | OWNER alice가 양도 전에 그룹 나가기, 또는 자신을 제거 | 409 `OWNER_MUST_TRANSFER` |
| GRP-11 | I | bob이 S 담당자 | alice가 bob 제거 / bob이 스스로 나가기 | 409 `MEMBER_HAS_RESPONSIBILITY` (DB 복합 FK로도 거부됨). SPC-12 이후에는 성공 |
| GRP-11a | I | carol이 진행 중 인계의 인수자 | alice가 carol 제거 / carol이 나가기 | 409 `MEMBER_HAS_RESPONSIBILITY` (S5) |
| GRP-12 | I | DB 직접 삽입 | 그룹 멤버가 아닌 사용자를 `space.assignee_id`나 `group.owner_id`에 넣음 | FK 제약 위반 |
| GRP-13 | I | dave가 G 멤버 | alice가 dave 제거 → 다시 초대, dave 수락 → dave 스스로 나가기 | `group_member`에는 현재 상태만 남음. `group_member_history`에는 JOINED → REMOVED → JOINED → LEFT 네 건이 실행자·시각과 함께 쌓임 |
| GRP-14 | I | 이력 존재 | `group_member_history` 행을 UPDATE, DELETE, TRUNCATE (DB 직접, 정리 작업 설정 없이) | DB 트리거가 거부 |
| GRP-15 | I | 제거된 멤버 | 그 사용자를 S의 담당자로 지정 (DB 직접 삽입 포함) | 애플리케이션 400 `NOT_GROUP_MEMBER`, DB에서도 FK 위반 |
| GRP-16 | A | bob이 업무용 전화번호 등록 | dave(G 멤버)와 mallory(그룹 밖)가 G 상세·멤버 목록 조회 | dave: 200, 그룹 이름, OWNER, 멤버의 이름·이메일·업무용 전화번호. mallory: 404 |
| GRP-17 | A | – | 멤버 이력 조회 (alice / dave) | alice 200, 시간순 / dave 403 |
| GRP-18 | A | – | 그룹 이름 수정 (alice / bob) | 200 / 403 |

### 3.2 초대 (INV)
| ID | 레벨 | 전제 | 행위 | 기대 결과 |
|---|---|---|---|---|
| INV-01 | I | carol은 가입했고 G 멤버가 아님 | alice가 carol의 이메일로 초대 | 201. 대기 중 초대 1건, 만료는 7일 뒤. 커밋 후 초대 메일 1통(링크는 받은 초대 화면) |
| INV-02 | I | 가입하지 않은 이메일 `new@` | alice가 초대 → `new@`로 가입·인증 | 초대 201, 메일 발송. 인증 후 받은 초대 목록에 그 초대가 보임 |
| INV-03 | A | carol에게 대기 중 초대 2건(G, H), 만료·취소된 초대 1건 | carol이 받은 초대 목록 조회 | 대기 중이고 만료 전인 2건만 `{id, groupName, inviterName, expiresAt}` |
| INV-04 | I | carol에게 대기 중 초대 | carol이 수락 | 200. carol이 G 멤버가 됨. `group_member_history`에 JOINED(실행자 carol). 초대는 수락됨 |
| INV-05 | A | carol에게 온 초대 | mallory가 그 초대를 수락·거절 | 404 (남의 초대가 있다는 사실을 드러내지 않음) |
| INV-06 | I | 초대 후 7일 경과 | carol이 수락 | 409 `INVITATION_NOT_PENDING`. 목록에서도 사라짐 |
| INV-07 | I | 대기 중 초대 | carol이 거절 | 204. 멤버가 아님. 이후 다시 초대할 수 있음 |
| INV-08 | I | 대기 중 초대 | alice가 취소 → carol이 수락 | 취소 204 / 수락 409 `INVITATION_NOT_PENDING` |
| INV-09 | I | carol에게 대기 중 초대 | alice가 같은 이메일로 다시 초대 | 201. 이전 초대는 무효, 대기 중 초대는 1건 |
| INV-10 | A | dave는 이미 G 멤버 | dave 이메일로 초대 | 409 `ALREADY_GROUP_MEMBER` |
| INV-11 | A | – | bob(OWNER 아님)이 초대, 그룹의 초대 목록 조회, 초대 취소 | 403 |
| INV-12 | A | – | 이메일 형식 오류 | 400 |
| INV-13 | I | – | 가입한 이메일과 가입하지 않은 이메일로 각각 초대 | 두 응답의 형태가 같음 (가입 여부를 드러내지 않음) |
| INV-14 | I | 대기 중 초대가 있는 G가 삭제됨 | carol이 수락 / 목록 조회 | 409 `INVITATION_NOT_PENDING` / 목록에 없음 |
| INV-15 | A | 대기·수락·만료된 초대 | alice가 G의 초대 목록 조회 | 대기 중인 초대만 |

### 3.3 스페이스와 담당자 (SPC)
| ID | 레벨 | 전제 | 행위 | 기대 결과 |
|---|---|---|---|---|
| SPC-01 | A | – | alice가 스페이스 생성 `{name}` | 201. 담당자 없음. `spaceCode` 없음 (⚠️ as-is: 서버가 UUID `spaceCode` 발급) |
| SPC-02 | I | 진행 중 인계 있음 | 스페이스 이름 변경, 삭제 요청 | 409 `HANDOVER_IN_PROGRESS` (S5) (⚠️ as-is 400) |
| SPC-03 | I | – | 스페이스 삭제 완료 | 스페이스 행에만 `deleted_at`. 하위 자료는 스페이스 상태로 판정 (SDEL, PURGE) |
| SPC-04 | A | bob | 대시보드 내 스페이스 (page) | 본인이 참여한 스페이스(담당자이거나 진행 중 인계의 인수자), 페이지당 7개, `{callPage,totalPage,listCount,list}` (S7) |
| SPC-05 | U | listCount=0 | 페이지 응답 | totalPage=1, callPage=1 (S7) |
| SPC-06 | U | callPage > totalPage | 페이지 응답 | callPage=totalPage로 보정 (S7) |
| SPC-07 | A | bob | 프로필 내 스페이스 (cursor) | 본인이 참여한 스페이스 (S7) |
| SPC-08 | A | alice | 그룹 관리 화면의 스페이스 목록 (G, page) | G의 삭제되지 않은 모든 스페이스. 스페이스명, 담당자명(미배정이면 null), 진행 중 인계 id(S5 전에는 null), 대기 중 삭제 요청 여부 |
| SPC-09 | A | dave (G 멤버) | G의 스페이스 목록 / S 상세 조회 | 403 / 404 (스페이스의 존재를 드러내지 않음) |
| SPC-10 | I | S2 담당자 없음 | alice가 S2의 첫 담당자로 carol 지정 | S2.assignee=carol. `AssignmentChange(INITIAL)` 기록, 인계 프로세스 없음 |
| SPC-11 | I | S 담당자=bob | alice가 첫 담당자 지정 API로 carol 지정 | 409 `ASSIGNEE_ALREADY_SET` "담당자 변경은 인계 절차 또는 긴급 재지정으로만 할 수 있습니다." |
| SPC-12 | I | S 담당자=bob, 인계 없음 | alice가 사유와 함께 carol로 긴급 재지정 | S.assignee=carol, `AssignmentChange(FORCED, from=bob, to=carol, 실행자=alice, 사유)` 기록. bob은 이후 S 접근 시 404 |
| SPC-13 | I | bob→carol 인계 진행 중 | alice가 dave로 긴급 재지정 | 진행 중 인계가 "긴급 재지정" 사유로 취소되고 잠금이 풀림. carol 읽기 권한 소멸, S.assignee=dave (S5) |
| SPC-14 | A | – | 사유 없이 긴급 재지정 / G 멤버가 아닌 mallory로 재지정 | 400 / 400 `NOT_GROUP_MEMBER` |
| SPC-15 | I | – | alice가 대상 없이(null) 긴급 재지정 → 이후 carol 지정 | 첫 단계에서 S 담당자 미배정, `FORCED(to=null)` 기록. 다음 지정은 `REFILL`로 기록 (`INITIAL` 아님) |
| SPC-16 | A | S | 담당자 변경 이력 조회 (alice) | INITIAL → HANDOVER → FORCED → REFILL 순서로 유형·이전·새 담당자·실행자·사유·시각 반환 (HANDOVER는 S5) |
| SPC-17 | I | 담당자가 있었던 적이 없는 스페이스 | 첫 지정 | `INITIAL`로 기록 |
| SPC-18 | I | 변경 이력 존재 | `assignment_change` 행을 UPDATE, DELETE, TRUNCATE (DB 직접, 정리 작업 설정 없이) | DB 트리거가 거부 |
| SPC-19 | A | – | S 상세 조회 (alice / bob) | 200. 스페이스명, 그룹, 담당자. 삭제된 스페이스는 404 |
| SPC-20 | A | – | 스페이스 이름 변경 (alice / bob) | 200 / 403 |

### 3.4 스페이스 삭제 (SDEL)
| ID | 레벨 | 전제 | 행위 | 기대 결과 |
|---|---|---|---|---|
| SDEL-01 | I | S 담당자=bob | alice가 본인 재확인 후 삭제 요청 | 대기 중 요청 1건(요청자 alice, 만료 7일 뒤). S는 그대로 |
| SDEL-02 | I | SDEL-01 이후 | bob이 본인 재확인 후 승인 | S 삭제됨. 이후 모든 사용자에게 404 |
| SDEL-03 | I | bob이 먼저 요청 | alice가 승인 | S 삭제됨 |
| SDEL-04 | I | alice가 요청 | alice가 스스로 승인 | 409 `SELF_APPROVAL_NOT_ALLOWED` |
| SDEL-05 | I | S2 담당자 없음 | alice가 삭제 요청 | 대기 없이 즉시 삭제 |
| SDEL-06 | I | alice가 S3의 담당자를 겸함 | alice가 삭제 요청 | 대기 없이 즉시 삭제 |
| SDEL-07 | A | – | dave, mallory가 요청·승인·거절 / carol(인수자)이 승인·거절 | 404 / 403 |
| SDEL-08 | I | 대기 중 요청 | 상대방이 거절 (사유 선택) | 요청은 거절됨, S 유지 |
| SDEL-09 | I | 대기 중 요청 | 요청자가 철회 | 요청은 철회됨, S 유지. 상대방이 철회하려 하면 403 |
| SDEL-10 | I | 요청 후 7일 경과 | 상대방이 승인 | 409 `DELETION_REQUEST_NOT_PENDING`. 새 요청은 가능 |
| SDEL-11 | I | 대기 중 요청 있음 | 다시 요청 | 409 `DELETION_REQUEST_EXISTS` |
| SDEL-12 | I | 대기 중 요청 | 긴급 재지정 / OWNER 양도 | 요청이 무효가 됨. 이후 승인 409 `DELETION_REQUEST_NOT_PENDING` |
| SDEL-13 | I | 대기 중 요청 | 인계 시작 | 요청이 무효가 됨 (S5) |
| SDEL-14 | I | 인계 진행 중 | 삭제 요청 | 409 `HANDOVER_IN_PROGRESS` (S5) |
| SDEL-15 | A | – | 재확인 없이·틀린 값으로 요청 / 승인 | 400 `REAUTH_FAILED`. 상태 변화 없음 |
| SDEL-16 | I | bob 부재 | alice가 사유와 함께 담당자를 비우는 긴급 재지정 → 삭제 요청 | 즉시 삭제 |
| SDEL-17 | A | 대기 중 요청 / 요청 없음 | alice·bob이 S의 삭제 요청 조회 | 200 `{requestedBy, requestedAt, expiresAt}` / 404 |
| SDEL-18 | I | 동시에 두 요청 | – | 정확히 1건만 성공 (스페이스당 대기 중 요청 1건 유니크 제약) |

### 3.5 보관과 영구 삭제 (PURGE)
| ID | 레벨 | 전제 | 행위 | 기대 결과 |
|---|---|---|---|---|
| PURGE-01 | I | G 삭제 후 29일 | 정리 작업 실행 | 아무것도 지우지 않음 |
| PURGE-02 | I | G 삭제 후 30일 | 정리 작업 실행 | 그룹, 스페이스, `group_member`, `group_member_history`, `assignment_change`, 초대, 삭제 요청 행이 물리 삭제됨 |
| PURGE-03 | I | S만 삭제 후 30일, G는 유지 | 정리 작업 실행 | S와 S의 `assignment_change`, 삭제 요청이 물리 삭제됨. G와 다른 스페이스는 그대로 |
| PURGE-04 | I | S1을 먼저 삭제, 이어서 G 삭제, 10일 뒤 | G의 `deleted_at`을 지워 복구 (운영자 작업 재현) | G와 S2는 다시 접근 가능. S1은 삭제 상태 그대로 |
| PURGE-05 | I | dave 탈퇴, dave의 기록은 G에만 있음 | G 영구 삭제 | dave의 이름·이메일이 지워짐 |
| PURGE-06 | I | dave 탈퇴, dave의 기록이 G와 H에 있음 | G만 영구 삭제 | dave의 이름·이메일 유지 |
| PURGE-07 | I | 정리 작업 트랜잭션 설정 | 이력 테이블 DELETE | 허용 (GRP-14·SPC-18의 예외) |
| PURGE-08 | I | alice가 OWNER인 G가 보관 중 (다른 활성 그룹 지위 없음) | alice 탈퇴 | 성공 (USER-05의 예외) |

## 4. 인계 프로세스 (HO)

### 4.1 시작
| ID | 레벨 | 전제 | 행위 | 기대 결과 |
|---|---|---|---|---|
| HO-01 | I | bob의 파일이 모두 인수인계서에 첨부됨 | bob이 carol을 인수자로 인계 시작 | 서명 상태 `ASSIGNOR_TURN`. 서명자 3명(인계자 bob, 인수자 carol, 관리자 alice = 시작 시점의 OWNER). 스페이스가 즉시 읽기 전용이 되고, carol은 S 읽기 가능 |
| HO-02 | I | 진행 중 인계 있음 | 인계 다시 시작 | 409 "현재 진행 중인 인수인계가 있습니다..." |
| HO-03 | I | – | 인수자로 bob 자신을 지정 | 400 "본인 스스로에게 인계할 수 없습니다." |
| HO-04 | A | mallory는 G 멤버가 아님 | mallory를 인수자로 지정 | 400 "그룹 멤버에게만 인계할 수 있습니다." |
| HO-05 | I | bob의 파일 a.pdf가 첨부되지 않음 | 인계 시작 | 400, 메시지에 `a.pdf` 포함, 인계 프로세스 미생성 `🔁 D-4` |
| HO-05a | I | S의 휴지통에 항목 1개 | bob이 인계 시작 | 409 `TRASH_NOT_EMPTY`, 인계 프로세스 미생성 |
| HO-06 | I | 첨부되지 않은 파일이 **삭제됨** | 인계 시작 | 성공 (⚠️ as-is: 삭제된 파일도 누락으로 판정) |
| HO-07 | I | carol이 과거에 S의 담당자였음 | 인계 시작 | 성공. 별도의 멤버십 행을 만들거나 재사용하지 않음 |
| HO-08 | – | (삭제) | – | OWNER는 `owner_id NOT NULL`로 항상 존재하므로 "관리자 없음" 상태가 생길 수 없음 (GRP-12) |
| HO-09 | I | 동시에 두 요청으로 인계 시작 | – | 정확히 1건만 성공. 스페이스당 진행 중 인계 1건 유니크 제약 (⚠️ as-is: 경쟁 상태 가능) |
| HO-08a | A | – | OWNER alice가 S의 인계 시작 (alice는 담당자 아님) | 403 (⚠️ as-is: 200) |

### 4.2 서명 (현행 단위 테스트 8건 포함)
| ID | 레벨 | 전제 | 행위 | 기대 결과 |
|---|---|---|---|---|
| HO-10 | U | ASSIGNOR_TURN | bob 서명 | RECEIVER_TURN, bob signedAt 기록 |
| HO-11 | U | RECEIVER_TURN | carol 서명 | ADMIN_TURN |
| HO-12 | U | ADMIN_TURN | alice 서명 | COMPLETED. `S.assignee`=carol. bob은 이후 S 접근 시 404 (정책 4.3 제5항) |
| HO-13 | U | ASSIGNOR_TURN | carol 서명 | 400 "현재 차례에 서명할 권한이 없습니다." |
| HO-14 | U | – | mallory 또는 dave 서명 | 404 (정책 4.3 제5항) (⚠️ as-is: 400) |
| HO-15 | U | COMPLETED | 서명 | 400 "이미 완료된 인계 절차입니다." |
| HO-16 | U | 거부(취소)됨 | 서명 | 400 "이미 취소된 인계 절차입니다." |
| HO-17 | U | alice(OWNER)가 S2의 담당자를 겸함 | alice가 dave에게 인계를 시작하고, ASSIGNOR_TURN과 ADMIN_TURN에서 각각 서명 | 두 번 모두 성공. 첫 서명 뒤 상태는 RECEIVER_TURN이며, 서명 한 번으로 ADMIN_TURN까지 넘어가지 않음 |
| HO-18 | A | 인계 프로세스 상세 조회 | – | `{stepStatus, spaceId, assignorId, assigneeId, adminId, *SignedAt, rejection}`. 권한 검사를 조회보다 먼저 함 (⚠️ as-is: 조회 후 멤버 검사) |
| HO-19 | I | COMPLETED 이후 | carol이 챗봇·파일 사용 | 허용 (carol이 새 담당자) |
| HO-19a | A | ASSIGNOR_TURN, bob 2단계 인증 켜짐 | bob이 올바른 TOTP와 함께 서명 / TOTP 없이·틀린 값으로 서명 | 성공 / 400 `REAUTH_FAILED`, 상태 변화 없음 (정책 5.3, 7.5) |
| HO-19b | A | RECEIVER_TURN, carol 2단계 인증 꺼짐 | carol이 비밀번호와 함께 서명 / 비밀번호 없이 서명 | 성공 / 400 `REAUTH_FAILED` |
| HO-19c | I | – | 서명 재확인 5회 연속 실패 | 계정 잠금(정책 7.2). 인계 상태 변화 없음 |

### 4.3 서명 거부 (= 인계 취소)
| ID | 레벨 | 전제 | 행위 | 기대 결과 |
|---|---|---|---|---|
| HO-20 | I | 각 단계(ASSIGNOR/ASSIGNEE/ADMIN_TURN) | 그 단계의 서명자(bob / carol / alice)가 사유와 함께 거부 | 프로세스는 거부(취소) 상태로 **보존**되고 거부자·사유·시각이 기록됨. 잠금 해제. carol의 S 읽기 권한 소멸 (⚠️ as-is: 서명 테이블 soft delete) |
| HO-21 | I | COMPLETED | 거부 | 400 "이미 완료된 인계는 거부할 수 없습니다." |
| HO-22 | A | – | mallory 또는 dave가 거부 | 404 (정책 4.3 제5항) (⚠️ as-is: 누구나 취소 가능 200) |
| HO-23 | I | 거부 이후 | 인계 다시 시작 | 성공. 이전 거부 건은 이력으로 남음 |
| HO-24 | A | – | 사유 없이(공백) 거부 | 400 |
| HO-25 | U | ASSIGNOR_TURN (carol 차례 아님) | carol이 거부 | 400 "현재 차례에 거부할 권한이 없습니다." 인계 상태 변화 없음 |
| HO-26 | U | RECEIVER_TURN (bob은 이미 서명) | bob이 거부 | 400. 인계자는 자기 서명 뒤에는 취소할 수 없음 |

### 4.4 인계 진행 중 잠금 (인계를 시작한 순간부터)
| ID | 레벨 | 행위 (진행 중 인계 있음, ASSIGNOR_TURN 포함) | 기대 결과 |
|---|---|---|---|
| HO-30 | I | 파일 업로드 / 이름 변경 / 삭제 / 이동 | 409 (⚠️ as-is 400) |
| HO-31 | I | 폴더 생성 / 이름 변경 / 삭제 / 이동 | 409 |
| HO-31a | I | 휴지통 조회·복구·영구 삭제·비우기 | 409 |
| HO-32 | I | 스페이스 수정 / 삭제 | 409 |
| HO-33 | I | 인계 완료 또는 거부 후 같은 작업 | 성공 |
| HO-34 | I | ASSIGNOR_TURN에서 bob이 인수인계서 수정 | 409 "인계 진행 중에는 수정할 수 없습니다. 인계를 취소한 뒤 수정하세요." (⚠️ as-is: ASSIGNOR_TURN까지 수정 가능) |

## 5. 인수인계서 (DOC)

| ID | 레벨 | 전제 | 행위 | 기대 결과 |
|---|---|---|---|---|
| DOC-01 | I | bob(담당자) | spaceId로 문서 생성, 제목·내용 생략, role="회계" | title="회계 인수인계서", text=`{"title":"회계 인수인계서","role":"회계","modules":[]}` |
| DOC-02 | U | title·role 모두 공백 | 생성 | title="인수인계서" |
| DOC-03 | I | bob의 문서가 이미 있음 | 다시 생성 | 400 "이미 해당 스페이스에 인수인계 문서가 존재합니다..." `🔁 D-5` |
| DOC-04 | I | carol(인수자, 인계 진행 중) | 문서 생성 | 403 (⚠️ as-is: 400 "활성 담당자만...") |
| DOC-05 | I | 인계 진행 중 (어느 단계든) | bob이 새 문서 생성 | 409 "인계 진행 중에는 수정할 수 없습니다..." (⚠️ as-is: ASSIGNOR_TURN에서는 생성 가능) |
| DOC-06 | I | 파일 f1, f2 | 생성 시 `referencedFileIds=[f1]` | f1 첨부됨, f2 미첨부 `🔁 D-4` |
| DOC-07 | I | f1 첨부됨 | 수정 시 `referencedFileIds=[f2]` | f1 미첨부, f2 첨부 |
| DOC-08 | I | f1 첨부됨 | 수정 시 `referencedFileIds` 생략 (제목만 수정) | 첨부 상태 유지 (⚠️ as-is: 전부 해제) |
| DOC-09 | I | – | 모듈 JSON만 수정 | text만 바뀌고 title·role은 그대로 |
| DOC-10 | I | – | 다른 폴더로 이동 / targetFolderId=null | folderId 변경 / 루트로 이동 |
| DOC-11 | I | – | bob이 문서 삭제 | soft delete, 이후 다시 생성 가능 (⚠️ as-is: 항상 실패) |
| DOC-12 | A | – | 내 문서 조회 (userSpaceId) — 문서 없음 | 404 |
| DOC-13 | A | – | 스페이스 루트 / 폴더별 문서 목록 | 삭제되지 않은 문서, 최신순 |
| DOC-14 | U | 각 인계 상태별 | 정책 조회 | 아래 정책 표와 같은 `canEdit / canGeneratePdf / lockReason` |

**DOC-14 정책 표** (canEdit 열은 확정. PDF 관련 열은 `🔁 D-5` 서버 생성과 스냅샷 결정에 따라 바뀐다)
| 상태 | 요청자 | canEdit | canGeneratePdf | lockReason |
|---|---|---|---|---|
| 진행 중 인계 없음 | 담당자 | true | false | "전임자 서명 완료 상태에서만 PDF를 생성할 수 있습니다." |
| 진행 중 인계 없음 | OWNER | false | false | "담당자만 수정할 수 있습니다." |
| ASSIGNOR_TURN | – | false ⚠️(as-is true) | false | "인계 진행 중에는 수정할 수 없습니다. 인계를 취소한 뒤 수정하세요." |
| RECEIVER_TURN, PDF 미생성 | bob 또는 carol | false | true | null |
| RECEIVER_TURN, PDF 미생성 | alice | false | false | "전임자 또는 인수자만 PDF를 생성할 수 있습니다." |
| RECEIVER_TURN, PDF 생성됨 | – | false | false | "PDF가 이미 생성되었습니다." |
| ADMIN_TURN | – | false | false | "인수자 서명 완료 이후에는 인수인계서가 잠깁니다." |
| 인계 완료 후 이전 담당자 | – | – | – | 접근 불가 (404, 정책 4.3 제5항) |

| ID | 레벨 | 전제 | 행위 | 기대 결과 |
|---|---|---|---|---|
| DOC-20 | I | canEdit=false | 수정 / 모듈 수정 / 이동 | 인계 잠금이면 409, 권한 없음이면 403. 응답에 lockReason 포함 (⚠️ as-is: 400) |
| DOC-21 | I | RECEIVER_TURN, bob | PDF 저장 (folderId 생략) | 루트의 "인수인계서" 시스템 폴더에 PDF 저장(폴더가 없으면 생성), pdfGeneratedAt·By 기록 |
| DOC-22 | I | DOC-21 이후 | PDF 다시 저장 | 400 "PDF가 이미 생성되었습니다." |
| DOC-23 | I | mdFile 포함 | PDF 저장 | 커밋 이후 RAG 임베딩 작업이 등록됨 |
| DOC-24 | I | 다른 스페이스의 spaceId 전달 | PDF 저장 | 400 "인수인계 문서와 스페이스 정보가 일치하지 않습니다." |
| DOC-25 | I | 같은 문서에 동시 PDF 저장 2건 | – | 1건만 성공 (비관적 락) |
| DOC-26 | U | 모듈 JSON 스키마 위반 | 저장 | 400 `🔁 D-5` (as-is: 검증 없음) |

## 6. 파일 · 폴더 (FILE / TRASH)

> 기준: [`정책.md`](./정책.md) 제8장. 저장소는 RustFS 컨테이너, 적합성 테스트(`s3-conformance`, 필수 아님)는 AWS 에뮬레이터 (`DESIGN_REVIEW.md` 6.8). 경계값과 실패 경로, 테스트 클래스 대응은 이슈 [#13](https://github.com/Sanggeun-Cho/reCapstone/issues/13)의 테스트 명세에 있다.

### 6.1 업로드와 목록 (FILE)
| ID | 레벨 | 전제 | 행위 | 기대 결과 |
|---|---|---|---|---|
| FILE-01 | I | bob | 파일 2개 업로드 (폴더 생략) | 201, 최상위에 2건. 저장소 키 `spaces/{S}/files/{uuid}`, 원본 이름·크기 보존. 커밋 후 `FileUploaded` 이벤트 2건 |
| FILE-02 | I | – | 빈 파일 포함 업로드 | 빈 파일은 건너뛰고 나머지만 저장. 응답에 건너뛴 이름 포함 |
| FILE-03 | I | – | 확장자 없는 파일 | 저장됨. 내려받기 전용, Content-Type `application/octet-stream` (⚠️ as-is: 저장명 `uuid.`) |
| FILE-04 | A | – | 목록 조회 (폴더 생략) | 폴더 먼저, 그다음 파일, 각각 이름순, 페이징 없음. `{id, type, name, size, contentType, inlineViewable, uploaderName, uploaderWithdrawn, createdAt}`. 저장소 주소 없음. 휴지통 항목 제외 |
| FILE-05 | A | – | 내려받기 주소 발급 | `{url, expiresAt}`(5분). 주소로 받으면 `attachment`, UTF-8 파일명 |
| FILE-06 | A | docx 파일 | 바로 열기 주소 요청 | 400 (바로 열 수 없는 형식) (⚠️ as-is: PDF 변환) |
| FILE-07 | A | png 파일 | 바로 열기 주소 요청 | `inline`, `image/png` |
| FILE-07a | I | 내용이 HTML인 `a.png` | 업로드 → 바로 열기 요청 | 업로드 성공, `inlineViewable=false`, 바로 열기 400 |
| FILE-07b | A | `a.svg` | 바로 열기 요청 | 400 (SVG는 내려받기 전용) |
| FILE-07c | I | 실제 PNG `a.txt`, 내용이 HTML인 `b.txt` | 각각 `.png`로 이름 변경 | `a.png`는 바로 열기 가능, `b.png`는 내려받기 전용 |
| FILE-08 | I | – | 파일 이름 변경 / 삭제 | 반영 / 휴지통으로 이동 (목록에서 제외) |
| FILE-09 | I | – | 폴더 생성 → 하위 목록 조회 | 트리 구조 반영 |
| FILE-10 | I | – | 존재하지 않는 폴더로 이동 | 404 |
| FILE-11 | I | – | 폴더를 자기 자신으로 이동 | 400 `INVALID_MOVE_TARGET` |
| FILE-12 | I | A ⊃ B | A를 B 아래로 이동 | 400 `INVALID_MOVE_TARGET` (⚠️ as-is: 허용되어 순환 발생) |
| FILE-13 | I | 하위 항목이 있는 폴더 | 삭제 | 폴더째 휴지통으로, 응답에 함께 옮긴 개수 (⚠️ as-is: 부모만 삭제) |
| FILE-14 | I | 다른 스페이스의 폴더 | 그 폴더로 이동 | 404 |
| FILE-15 | I | 같은 폴더에 `보고서.pdf` | `보고서.PDF`, `보고서.pdf` 업로드 | `보고서 (1).PDF`, `보고서 (2).pdf`로 저장 |
| FILE-16 | I | 같은 폴더에 `a.txt` | 다른 파일 이름을 `A.TXT`로 변경 / `a.txt` 폴더 생성 | 409 `NAME_CONFLICT` |
| FILE-17 | I | – | NFD 한글 이름 업로드 후 NFC 같은 이름 업로드 | 두 번째는 번호가 붙음. 저장된 이름은 NFC |
| FILE-18 | I | 깊이 10인 폴더 | 그 안에 폴더 생성 / 깊이 2 트리를 깊이 9 폴더로 이동 | 400 `FOLDER_DEPTH_EXCEEDED` |
| FILE-19 | I | 업로드 중 DB 오류로 롤백 | – | 저장소에 객체가 남지 않음 |
| FILE-29 | I | 같은 폴더에 `a.pdf` | `REPLACE`로 `a.pdf` 업로드 | id 유지, 내용 교체. 휴지통에 이전 내용 `a.pdf` 1건 |
| FILE-30 | I | – | 같은 폴더에 `a.pdf`를 두 요청이 동시에 업로드 | 둘 다 201, `a.pdf`와 `a (1).pdf` |
| FILE-31 | I | – | 정상 파일 + 이름 규칙 위반 파일을 한 요청으로 | 201, 정상 파일만 저장, 실패 목록에 위반 파일. 실패 파일의 객체 없음 |
| FILE-32 | I | 업로드가 저장소 전송 중 | 그 사이 인계 시작 | 업로드 409 `HANDOVER_IN_PROGRESS`, 저장 없음, 객체 없음 |
| FILE-40 | I | 대상이 파일 | 업로드·폴더 생성·이동의 대상 폴더로 파일 id / 목록 조회의 `folderId`로 파일 id / 폴더에 내려받기 주소 요청 | 400. 앞의 셋은 `INVALID_MOVE_TARGET`, 나머지 둘은 `INVALID_INPUT`. `detail`은 "무슨 일 + 어떻게": 폴더가 아닙니다. 폴더를 골라 주세요(앞의 넷) / 폴더는 내려받을 수 없습니다. 파일을 골라 주세요. 폴더를 자기 자신·하위로 옮길 때(FILE-11·12)는 기존 `INVALID_MOVE_TARGET` 문구 |
| FILE-41 | I | 업로드한 파일이 모두 실패하고 사유가 섞임(이름 오류 400 + 저장소 오류 503) | 파일 순서를 바꿔 업로드 | 어느 순서든 503 `STORAGE_UNAVAILABLE`. 서버 쪽 원인이 있으면 그쪽, 없으면 파일 순서상 첫 사유. `failed`에는 파일별 사유가 모두 있음 |
| FILE-42 | I | 폴더 생성·이름 변경·이동 | API로 호출 | 응답 조립에 쓰는 SQL이 서비스 직접 호출보다 3회 이하로 더 많다(권한 확인 2회 + 항목 조회 1회). 휴지통 여부 재귀 조회와 상위 경로 조회는 다시 하지 않음 |
| FILE-42d | I | 쓰기 응답용 항목 조회 | 같은 스페이스의 항목 id / 다른 스페이스의 항목 id | 같은 스페이스는 항목을 돌려준다. 다른 스페이스의 id는 404 `NOT_FOUND` |
| FILE-43 | U | 내려받기 `Content-Disposition` | 이름이 ASCII / 한글 / 따옴표·역슬래시·제어 문자 | `filename="<대체값>"; filename*=UTF-8''<인코딩>`. 대체값은 ASCII가 아닌 문자·`"`·`\`·제어 문자를 `_`로 바꾼 것 (구형 클라이언트용) |
| FILE-44 | U | 폴더 깊이 제한 | 깊이 + 하위 높이가 10 이하 / 초과 | 10 이하면 허용, 넘으면 거부. 폴더 생성·이동·복구가 같은 규칙을 쓴다 |

### 6.2 휴지통 (TRASH)
| ID | 레벨 | 전제 | 행위 | 기대 결과 |
|---|---|---|---|---|
| TRASH-01 | A | 파일 f, 폴더 D(하위 2개) 삭제 | bob이 휴지통 조회 | f, D 2건만(하위는 D에 포함). `{id, type, name, originalPath, trashedAt, purgeAt}` |
| TRASH-02 | I | f 삭제 | f 복구 | 원래 폴더로 돌아옴 |
| TRASH-03 | I | f 삭제 후 원래 폴더도 삭제 | f 복구 | 최상위로 돌아옴 |
| TRASH-04 | I | f 삭제 후 같은 이름 파일 업로드 | f 복구 | `이름 (1)`로 복구 |
| TRASH-05 | I | D 삭제 | D 복구 | 하위 항목까지 함께 돌아옴 |
| TRASH-06 | I | D의 하위 g를 먼저 삭제, 그다음 D 삭제 | D 복구 | g는 휴지통에 남음 |
| TRASH-07 | I | 휴지통에 f | 영구 삭제 | DB 행과 저장소 객체 삭제, `FileRemoved` 이벤트 |
| TRASH-08 | I | 휴지통에 여러 항목 | 비우기 | 모두 영구 삭제 |
| TRASH-09 | I | 삭제 후 30일 - 1초 / 30일 | 정리 작업 | 그대로 / 영구 삭제 |
| TRASH-10 | A | – | alice, carol / dave가 휴지통 조회·복구 | 403 / 404 |
| TRASH-11 | I | 휴지통에 휴지통 아닌 항목 id | 복구·영구 삭제 | 404 |
| TRASH-14 | I | bob이 f 삭제 후 담당자가 dave로 바뀜 | dave가 휴지통 조회·복구 | 보이고 복구됨. bob은 404 |
| TRASH-15 | I | 휴지통의 폴더를 원래 폴더로 돌리면 10단계를 넘음 | 복구 | 최상위로 돌아옴 |
| TRASH-16 | I | 다른 스페이스의 폴더 | `original_parent_id`로 지정 | DB가 거부 (복합 FK) |
| TRASH-17 | I | 휴지통의 f, 원래 폴더 D도 휴지통 | D 영구 삭제 후 f 복구 | `original_parent_id`만 null, 최상위로 돌아옴 |
| STOR-01 | I | 객체 삭제 실패 | 영구 삭제 후 정리 작업 | 사용자 응답은 성공, 정리 작업이 객체를 지움 |
| STOR-02 | I | DB 기록이 없는 오래된 객체 / 최근 객체 | 고아 객체 정리 | 지움 / 남김 |
| STOR-03 | I | 스페이스 A의 휴지통 정리가 실패 | 정리 작업 | A는 그대로, 스페이스 B는 정리됨 |
| STOR-04 | I | 휴지통 정리 단계가 실패 | 정리 작업 | 삭제 대기열 재처리와 고아 객체 정리는 실행됨 |

## 7. 챗봇 (CHAT) — Spring AI + Ollama 대체 기준

| ID | 레벨 | 전제 | 행위 | 기대 결과 |
|---|---|---|---|---|
| CHAT-01 | I | bob, 모델 스텁 | 질문 `{question, spaceId}` | `{answer, sources:[{source,page}]}` 반환, 질문·답변·출처가 기록에 저장 |
| CHAT-02 | A | – | question 공백 / spaceId 누락 | 400 |
| CHAT-03 | I | 스페이스 S1, S2에 각각 문서 | S1에서 질문 | 검색 결과에 S2 문서가 **절대** 포함되지 않음 (spaceId 메타데이터 필터) |
| CHAT-04 | I | 모델 타임아웃 | 질문 | 504 또는 503, 기록 저장 안 함 (⚠️ as-is: 400 + "timeout/unreachable") |
| CHAT-05 | A | 기록 10건 | 기록 조회 size=4 (cursor 없음) | 최근 4건을 오래된 → 최신 순서로 반환 |
| CHAT-06 | A | – | 기록 조회 cursor=c | id < c 중 최근 4건 |
| CHAT-07 | I | 인계 완료 후 carol | 기록 조회 | `🔁 D-7` (as-is: bob의 기록은 보이지 않음) |
| CHAT-08 | I | 파일 업로드 | – | 임베딩 작업 상태 `PENDING → DONE`, 실패 시 `FAILED` + 재시도 `🔁 D-7` |
| CHAT-09 | I | 파일 삭제 | – | 해당 파일의 벡터 제거 `🔁 D-7` |
| CHAT-10 | U | sources 직렬화 실패한 과거 데이터 | 기록 조회 | sources=null, 나머지 필드는 정상 반환 |

## 8. 사용자 (USER)

> 기준: [`정책.md`](./정책.md) 7.6~7.8. 경로는 본인 기준(`/users/me`)이라 원본의 "id 없이 수정 → NPE" 케이스는 없어졌다.

| ID | 레벨 | 전제 | 행위 | 기대 결과 |
|---|---|---|---|---|
| USER-01 | A | bob | 내 정보 조회 | `{id, email, name, workPhone, twoFactorEnabled, createdAt}`. 비밀번호 해시와 TOTP 비밀키는 없음 |
| USER-02 | I | bob | 이름·업무용 전화번호 수정 | 지정한 필드만 변경. 업무용 전화번호는 비울 수 있음 |
| USER-03 | I | bob 세션 2개 | 현재 비밀번호와 새 비밀번호로 변경 | 성공. 다른 세션은 401, 현재 세션은 유지. 새 비밀번호로 로그인 성공 (⚠️ as-is: 해시가 적용되지 않아 실패) |
| USER-04 | A | bob | 틀린 현재 비밀번호로 변경 | 400. 실패 횟수에 포함 |
| USER-05 | I | – | alice(OWNER) / bob(S 담당자, 진행 중 인계의 인계자) / carol(진행 중 인계의 인수자)이 탈퇴 | 각각 409 `WITHDRAWAL_BLOCKED`. `reasons`: alice `[OWNER]` / bob `[ASSIGNEE, HANDOVER_PARTY]` / carol `[HANDOVER_PARTY]`. GRP-10·11과 같은 기준. 삭제되어 보관 중인 그룹의 지위는 제외 (PURGE-08). S2는 인계 확장 지점 대역으로, S5는 실제 인계로 확인한다 |
| USER-06 | A | – | 사용자 목록·검색 | 제공하지 않음. OpenAPI에도 없음 (⚠️ as-is: SQL 오류) |
| USER-07 | I | dave (탈퇴 조건 없음) | 본인 재확인 후 탈퇴 | 성공. 모든 세션 401. 그룹 멤버 행 삭제와 `group_member_history`에 탈퇴 기록. 이름·이메일은 DB에 남음 |
| USER-08 | A | dave 탈퇴, 과거 기록 보유 | alice가 G의 멤버 이력 조회 | dave의 이름과 탈퇴 여부(withdrawn=true)가 함께 내려옴 |
| USER-09 | I | dave 탈퇴 | 같은 이메일로 다시 가입·인증 | 성공. 새 id. 과거 이력은 이전 id에 그대로 |
| USER-10 | A | – | 본인 재확인 값 없이 / 틀린 값으로 탈퇴 | 400 `REAUTH_FAILED`. 탈퇴되지 않음 |
| USER-11 | A | bob이 업무용 전화번호 등록 | dave(같은 그룹)와 mallory(그룹 밖)가 bob 정보 조회 (S2 멤버 목록, GRP-16) | dave에게는 보이고, mallory는 조회 불가 |

## 9. 비기능 (NFR)

| ID | 레벨 | 항목 | 기대 결과 |
|---|---|---|---|
| NFR-01 | A | 업로드 크기 | 파일 하나가 200MB 초과, 21개, 요청 전체 500MB 초과 시 각각 413 / 400 / 413 (요청 전체 거부) |
| NFR-01d | I | 실제 서블릿 컨테이너, 정책 한도와 서블릿 한도를 같은 비율로 축소 | 파일 합계가 정확히 요청 한도 | 201 (multipart 경계·헤더는 세지 않는다) |
| NFR-01e | I | 위와 같음 | 파일 합계가 한도 +1바이트 | 413 `FILE_TOO_LARGE`, 저장 없음 |
| NFR-01f | I | 위와 같음 | 파일 1개가 한도 +1바이트 / 정확히 한도 | 413 `FILE_TOO_LARGE` / 201 |
| NFR-01g | I | 위와 같음, 볼 수 없는 사용자 | 정책 한도를 넘고 서블릿 한도 이내인 파일 | 404 (권한 먼저, 정책 4.3 제5항) |
| NFR-01h | I | 위와 같음 | 서블릿 한도를 넘는 파일(215KB)을 담당자·볼 수 없는 사용자가 업로드 | 둘 다 413 `FILE_TOO_LARGE`, 저장 없음. `detail`은 프레임워크 기본 문구가 아니라 정책 문구 |
| NFR-02 | I | 한글 파일명 | 업로드·목록·다운로드 전 구간에서 깨지지 않음 |
| NFR-03 | A | CORS | 허용된 origin만 통과, 자격 증명(쿠키) 허용. 와일드카드 origin은 쓰지 않음 |
| NFR-04 | I | 목록 API 쿼리 수 | 목록 1회 조회당 쿼리 수가 상수 (N+1 없음). 목록 대상 건수를 바꿔 두 번 조회했을 때 실행된 SQL 수가 같다. 측정은 테스트용 `QueryCounter`가 DB 연결을 감싸 JPA·MyBatis의 SQL을 모두 센다(배치는 1회). 대상 API는 [#14](https://github.com/Sanggeun-Cho/reCapstone/issues/14) 테스트 명세 |
| NFR-05 | A | OpenAPI | `/v3/api-docs`에 모든 엔드포인트, 요청·응답·오류 스키마, enum 값 노출 |
| NFR-06 | I | 마이그레이션 | 빈 DB에서 Flyway 적용 후 애플리케이션 기동 성공 |
| NFR-07 | – | 로그 | 요청 ID 포함, 비밀번호·토큰은 로그에 남지 않음 |
