# 작업 로드맵

> 정책 논의와 구현을 **파이프라인**으로 진행한다. 한 묶음(슬라이스)의 정책이 확정되면 바로 구현하고, 구현하는 동안 다음 슬라이스의 정책을 논의한다.
> 슬라이스 순서는 구현 의존성을 따른다. 앞 슬라이스가 없으면 뒤 슬라이스를 테스트할 수 없다.
> 배포는 하지 않는다(인프라 비용). 작업은 `dev` 브랜치에서 진행한다.
> 모든 PR은 CI 테스트(GitHub Actions)를 통과해야 `dev`에 머지된다 ([#3](https://github.com/Sanggeun-Cho/reCapstone/issues/3)).

## 1. 진행 방식

```
시간 →
논의:  [S0 기반] [S1 회원·인증] [S2 그룹 나머지] [S3 파일] [S4 문서] [S5 인계] [S6 챗봇] [S7 목록·알림] [S8 운영자]
구현:            [S0 기반]      [S1]            [S2]      [S3]     [S4]     [S5]     [S6]  [S7]          [S8]
```

- **논의 중 구현이 막히면**: 구현을 멈추지 않는다. 미정인 부분은 `🔁` 표시를 남긴 채 확정된 부분부터 구현한다.
- **스키마**: 처음에 `V1__init.sql` 하나로 다 만들지 않는다. 슬라이스마다 Flyway 마이그레이션(`V1`, `V2`, …)을 추가한다. 운영 데이터가 없으므로, 필요하면 나중에 하나로 합친다.
- **API 명세**: 미리 손으로 쓰지 않는다. 슬라이스마다 컨트롤러와 함께 springdoc으로 생성하고, 오류 스키마·enum·예시를 채운다.
- **ERD**: 슬라이스마다 마이그레이션에 맞춰 갱신한다.

## 2. 슬라이스

### 슬라이스 완료 기준
- `정책.md`에 해당 장이 있다.
- 마이그레이션과 엔티티가 있다.
- 해당 `TEST_SPEC.md` 케이스가 테스트로 작성되어 통과한다.
- OpenAPI에 해당 엔드포인트가 노출된다.

| 슬라이스 | 범위 | 필요한 결정 | 상태 | 대상 테스트 |
|---|---|---|---|---|
| **S0 기반** | 프로젝트 설정, DB·Flyway, 테스트 인프라(Testcontainers), 오류 응답 형식, 보안 골격(기본 거부), `AccessPolicy` 골격, 공통 엔티티(감사 필드) | ✅ D-10 JPA+MyBatis 조회 전용, ✅ D-11, ✅ D-12, ✅ D-13 PostgreSQL+PGVector, ✅ 코드 규약, ✅ RT 저장소 Redis(→ S1에서 세션 저장소로 대체) | ✅ 완료 ([#1](https://github.com/Sanggeun-Cho/reCapstone/issues/1)), CI ([#3](https://github.com/Sanggeun-Cho/reCapstone/issues/3)) | NFR-05·06·07 |
| **S1 회원·인증** | 가입·이메일 인증, 로그인·잠금, 2단계 인증(TOTP)·복구 코드, 세션·기기 관리, 비밀번호 변경·재설정, 본인 재확인, 내 정보, 탈퇴 | ✅ D-9(서버 세션), ✅ 1.9 회원 | ✅ 완료 ([#5](https://github.com/Sanggeun-Cho/reCapstone/issues/5)) | AUTH-*, USER-* |
| **S2 그룹·스페이스·권한** | 그룹, 초대, 멤버, OWNER 양도, 스페이스, 담당자 지정·긴급 재지정, 변경 이력, 권한 판정, 그룹 삭제, 스페이스 삭제(양쪽 동의), 30일 후 영구 삭제 작업 | ✅ D-1·D-2, ✅ 그룹 가입(초대 수락), ✅ 그룹·스페이스 삭제와 보관, ✅ D-8 일부(운영자는 S8) | ✅ 완료 ([#8](https://github.com/Sanggeun-Cho/reCapstone/issues/8), PR #12) | GRP-*, INV-*, SPC-01~03·08~20, SDEL-*, PURGE-*, AUTHZ 매트릭스, USER-05(일부)·08·11 |
| **S3 파일·폴더** | 업로드·다운로드, 폴더 트리, 이름 변경·이동·삭제, 미리보기 | ✅ D-6 저장소·전달 방식, ✅ 폴더 규칙, ✅ 이름 중복·덮어쓰기, ✅ 용량, ✅ 휴지통 | ✅ 완료 ([#13](https://github.com/Sanggeun-Cho/reCapstone/issues/13), PR #17) | FILE-*, TRASH-*, STOR-*, NFR-01·02, HO-05a·31a(S5) |
| **S4 인수인계서** | 문서 작성·수정, 모듈 스키마, 파일 첨부 | ✅ D-5 문서 단위·모듈(10종)·고정, ✅ D-4 첨부·제외·누락 파일, ✅ "인계 후 연락처" 모듈 없음, ✅ PDF·시스템 폴더 없음 | 정책 확정 ([#16](https://github.com/Sanggeun-Cho/reCapstone/issues/16)) | DOC-*, MOD-*, VAL-*, ATT-*, EXC-*, CHK-*, CL-*, IMP-*, DEL-*, FRZ-*, SNAP-*, TXT-*, EVT-*, CONC-*, AUTHZ 인수인계서 행 |
| **S5 인계 절차** | 시작, 잠금, 서명, 거부, 완료, 스냅샷 | ✅ D-3(6.2, 6.12), ✅ 서명 시 본인 재확인(S1), ✅ 스냅샷·PDF 제외(S4), ✅ 인수자 수락 없음, ✅ 관리자 = 서명 차례의 OWNER, ✅ 기한 14일, ✅ 인계 기록 조회 | 정책 확정 (#18) | HO-*, EXP-*, HIS-*, AUTHZ 인계 기록 행 |
| **S6 챗봇** | 임베딩 파이프라인, 질문·답변, 기록, 스페이스 격리 | ✅ D-7 지식 범위·대화 기록·동기화(아웃박스), ✅ LLM: 로컬 Ollama + OpenAI 호환, ✅ 질문 권한(담당자), ✅ 대화 기록 리셋·90일 보관 | 정책 확정 (#22) | CHAT-*, CTX-*, SRC-*, KNW-*, JOB-*, RCN-*, HIST-*, RST-*, PRG-*, PRM-*, LLM-*, AUTHZ 챗봇 행 |
| **S7 목록·알림** | S7-a 목록(대시보드·프로필 내 스페이스, 내 서명 차례), S7-b 알림 | ✅ D-12 페이징(S0), ✅ 목록 대상·페이징(6.14), ✅ 알림 수단·대상·메일(6.17) | ✅ 완료: S7-a ([#36](https://github.com/Sanggeun-Cho/reCapstone/issues/36)), S7-b ([#39](https://github.com/Sanggeun-Cho/reCapstone/issues/39), PR #45), 목록 정렬 ([#40](https://github.com/Sanggeun-Cho/reCapstone/issues/40), PR #41), 이름 공백 정리 (#50, PR #51) | SPC-04~07, TURN-*, NTF-*, SORT-* |
| **S8-a 운영자 계정과 운영 기록** | 운영자 역할, 첫 실행 때 운영자 생성(환경변수), 운영자 2단계 인증 강제, 운영자 추가, 추가 전용 운영 기록 | ✅ D-8 일부: 운영 전용 계정·2단계 인증 필수·운영 기록(6.15) | ✅ 완료 ([#25](https://github.com/Sanggeun-Cho/reCapstone/issues/25), PR #38) | OPS-01~65, USER-01 |
| **S8-b1 운영 조회** | 회원 검색·상세, 그룹·스페이스(보관 중 포함), 멤버·담당자 변경 이력, 인계 진행 상황·기록, 지워진 대화 기록(90일), 운영 기록 | ✅ D-8 일부: 운영자 조회 범위(6.18) | ✅ 완료 (#43, PR #49) | OPS-70~99 |
| **S8-b2 운영 변경·회원 정지** | 보관 중인 그룹·스페이스 복구(OWNER가 탈퇴한 보관 그룹은 막음, 정책 2.6 제5항), 진행 중 인계 강제 취소, 담당자 지정·비우기, 2단계 인증 초기화, 회원 정지·해제 | ✅ D-8 나머지: 변경 세부 규칙·정지 규칙(6.21) | ✅ 완료 (#44, PR #52, 후속 #53 PR #54) | OPS-100~169 |
| **S8-c 통계** | 운영 통계: 현황 카드(이용자·운영자·그룹·스페이스·인계·파일·자료 반영), 기간별 추이(가입·탈퇴·인계·챗봇 질문) | ✅ 통계 항목·형태(6.19) | ✅ 완료 ([#42](https://github.com/Sanggeun-Cho/reCapstone/issues/42), PR #48) | STAT-* |

### 프론트엔드 슬라이스 (FE)
백엔드 API가 모두 머지된 뒤 `frontend/`에 React + Vite + TypeScript로 만든다. 화면 구조와 디자인 방향은 `docs/intent/프론트-화면-구조.md`를 따른다. FE-0이 토대이고, 나머지는 모두 FE-0에 의존한다. FE PR은 상근님이 화면을 보고 머지한다.

| 슬라이스 | 범위 | 상태 |
|---|---|---|
| **FE-0 기반** | 프로젝트 설정, API 클라이언트(세션 쿠키·CSRF·오류 응답), 오류 메시지 매핑, 라우팅·인증 보호, 앱 틀, 디자인 값·쇼케이스, 모바일 편집 가드 | 구현 중 ([#55](https://github.com/Sanggeun-Cho/reCapstone/issues/55)) |
| **FE-1 인증·회원** | 가입, 메일 인증, 로그인, 2단계 인증, 내 정보 | 이슈 발행 ([#56](https://github.com/Sanggeun-Cho/reCapstone/issues/56)) |
| **FE-2 대시보드·알림** | 첫 화면 요약, 알림 목록 | 이슈 발행 ([#57](https://github.com/Sanggeun-Cho/reCapstone/issues/57)) |
| **FE-3 그룹·초대·멤버** | 그룹, 초대, 멤버 | 이슈 발행 ([#58](https://github.com/Sanggeun-Cho/reCapstone/issues/58)) |
| **FE-4 스페이스·파일** | 스페이스, 파일, 휴지통, 삭제 요청, 담당자 | 이슈 발행 ([#59](https://github.com/Sanggeun-Cho/reCapstone/issues/59)) |
| **FE-5 인수인계서 편집기** | 모듈 목록과 폼, 첨부, 미리보기 | 이슈 발행 ([#60](https://github.com/Sanggeun-Cho/reCapstone/issues/60)) |
| **FE-6 완성 문서 화면** | 공문서 형식 읽기 화면과 인쇄 | 이슈 발행 ([#61](https://github.com/Sanggeun-Cho/reCapstone/issues/61)) |
| **FE-7 인계 진행** | 시작, 서명·거부, 인계 기록, 핵심 흐름 E2E | 이슈 발행 ([#62](https://github.com/Sanggeun-Cho/reCapstone/issues/62)) |
| **FE-8 챗봇** | 질문·답변과 근거 링크 | 이슈 발행 ([#63](https://github.com/Sanggeun-Cho/reCapstone/issues/63)) |
| **FE-9 운영자 화면** | `/admin` | 이슈 발행 ([#64](https://github.com/Sanggeun-Cho/reCapstone/issues/64)) |

## 3. 범위에서 제외
| 항목 | 이유 |
|---|---|
| 배포, 운영 인프라, `main` 브랜치 | 인프라 비용. 필요해지면 다시 검토한다 |
| DESIGN_REVIEW 4.4 배포 전략, 4.5 이미지 최적화 | 배포하지 않음 |

## 3-1. 남은 과제
| 과제 | 관련 | 메모 |
|---|---|---|
| 메일 발송 비동기화와 SMTP 타임아웃 | S1 인증 메일, S2 초대 메일(`InvitationMailSender`) | 지금은 커밋 후 요청 스레드에서 바로 보내고 타임아웃이 없다. S1 수정 때 초대 메일 리스너도 함께 바꾼다. 알림 메일(S7-b)은 아웃박스로 보낸다. 인증·초대 메일은 그대로다 |
| 초대 메일 발송 횟수 제한 | S2 초대 (정책 2.4) | 같은 이메일·같은 그룹에 반복 초대로 메일을 보낼 수 있다. 제한 기준은 정하지 않았다 |
| 저장소 정리 작업의 규모 대응 | S3 파일 (`StorageCleanupServiceImpl`, `StorageDeletionServiceImpl`) | 고아 객체 정리는 저장소 객체마다 DB를 두 번 조회하고, 삭제 대기열 재시도에는 횟수 상한과 알림이 없다. 객체가 많아지면 일괄 조회와 상한·알림을 붙인다 |
| 인수인계서 PDF | S4 결정 (정책 9.5) | 베타에서 뺐다. 필요해지면 고정 문서·인계 스냅샷으로 서버에서 만든다 |

## 4. 현재 위치
- 백엔드: S0~S8 구현 완료(S7·S8: PR #38 #41 #45 #48 #49 #51 #52 #54).
- 프론트엔드: FE-0~FE-9 이슈 발행(#55~#64). 구현: **FE-0 기반** ([#55](https://github.com/Sanggeun-Cho/reCapstone/issues/55))
