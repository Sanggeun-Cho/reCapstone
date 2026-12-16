# 운영자가 한 명뿐이고 2단계 인증 수단을 모두 잃었을 때

> 기준: [`정책.md`](../정책.md) 10.2 제6항, 10.7 제6항. 결정 배경은 `DESIGN_REVIEW.md` 6.21.

운영자가 둘 이상이면 다른 운영자가 서비스에서 2단계 인증을 초기화한다(10.7 제6항). 이 문서는 운영자가 **한 명뿐**이고 그 운영자가 인증 앱과 복구 코드를 모두 잃어 운영자 기능을 쓸 수 없을 때, 서버 관리자가 DB와 Redis에서 직접 처리하는 절차다.

이 문서에는 실제 이메일, 비밀번호, 서버 주소 같은 값을 적지 않는다. 필요한 값은 처리하는 사람이 그 자리에서 확인한다.

## 1. 대상 운영자 확인
운영자 본인에게 가입한 이메일을 확인받고 `users`에서 id를 찾는다. `role = 'OPERATOR'`이고 탈퇴하지 않은(`deleted_at IS NULL`) 행이어야 한다.

```sql
SELECT id, role, status, totp_enabled_at
FROM users
WHERE email = :email AND role = 'OPERATOR' AND deleted_at IS NULL;
```

## 2. 2단계 인증 끄기 (한 트랜잭션)
아래 세 문장을 **한 트랜잭션**에서 실행한다. 서비스에서 초기화한 것과 같은 결과(비밀키·사용 시각·마지막 단계 지움, 복구 코드 모두 무효, 운영 기록 1행)를 남긴다.

```sql
BEGIN;

UPDATE users
SET totp_secret = NULL, totp_enabled_at = NULL, totp_last_step = NULL, updated_at = now()
WHERE id = :operatorId AND deleted_at IS NULL;

UPDATE recovery_code
SET deleted_at = now(), updated_at = now()
WHERE user_id = :operatorId AND deleted_at IS NULL;

INSERT INTO operation_log (operator_id, action, target_type, target_id, reason, occurred_at)
VALUES (:operatorId, 'TWO_FACTOR_RESET', 'USER', :operatorId, '단독 운영자 분실: 서버 관리자 DB 처리', now());

COMMIT;
```

운영 기록은 운영자 = 대상 = 그 계정으로 남긴다. 서비스 화면에서 본인 초기화는 막혀 있으므로(10.7 제7항) 이 행이 DB 처리의 흔적이 된다.

## 3. 세션 모두 끊기 (Redis)
세션은 Redis에 있다(Spring Session, 기본 이름공간 `spring:session`). 사용자 인덱스 키 하나만 지우면 세션 자체는 살아 있으므로, 세 종류의 키를 함께 지운다.

1. 사용자 인덱스 키에서 세션 id를 읽는다.
   `SMEMBERS spring:session:index:org.springframework.session.FindByIndexNameSessionRepository.PRINCIPAL_NAME_INDEX_NAME:<운영자 id>`
2. 읽은 세션 id마다 세션 키와 만료 키를 지운다.
   `DEL spring:session:sessions:<세션 id> spring:session:sessions:expires:<세션 id>`
3. 마지막으로 1의 인덱스 키를 지운다.

이름공간을 설정으로 바꾼 서버라면 `spring:session` 대신 그 값을 쓴다.

## 4. 다시 등록
운영자는 비밀번호로 로그인하면 2단계 인증 등록 화면만 쓸 수 있다(10.2 제2항). 새 인증 앱으로 등록하고 새 복구 코드를 안전한 곳에 보관한다.

## 예방
이 절차는 서버 관리자가 DB와 Redis에 직접 손을 대야 하므로 실수의 여지가 크다. **운영자 계정을 둘 이상 두어** 서로의 2단계 인증을 서비스에서 초기화할 수 있게 한다(10.2 제6항).
