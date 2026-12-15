package com.back.support;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.back.auth.domain.RecoveryCode;
import com.back.auth.domain.RecoveryCodeRepository;
import com.back.auth.support.RecoveryCodes;
import com.back.auth.support.SecretCipher;
import com.back.auth.support.Totp;
import com.back.common.error.BusinessException;
import com.back.operator.api.OperatorDto;
import com.back.operator.application.OperatorActionService;
import com.jayway.jsonpath.JsonPath;
import jakarta.servlet.http.Cookie;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

/**
 * 운영 변경·회원 정지 테스트 베이스 (TEST_SPEC 10장 "운영 변경·회원 정지", 이슈 #44).
 * 알림·인계·챗봇 도우미({@link NotificationTestSupport}) 위에 운영자 세 명을 더한다.
 * <ul>
 *   <li>{@code op1}: 운영자, 2단계 인증 켜짐 ("op1 확인 세션"으로 요청한다)</li>
 *   <li>{@code op0}: 운영자, 2단계 인증 꺼짐</li>
 *   <li>{@code op2}: 운영자, 2단계 인증 켜짐</li>
 * </ul>
 * 운영자 만들기와 2단계 로그인은 {@link OperatorTestSupport}와 같은 방식이다. 그 클래스는 그룹 픽스처만 상속해
 * 인계·알림 도우미를 쓸 수 없으므로 여기서 같은 픽스처를 다시 둔다.
 * "올바른 요청"은 {@code {reason: "운영 조치", reauth: {code: 지금 구간 코드}}}이다.
 */
public abstract class OperatorActionTestSupport extends NotificationTestSupport {

    protected static final String OP1 = "op1@example.com";
    protected static final String OP0 = "op0@example.com";
    protected static final String OP2 = "op2@example.com";
    protected static final String REASON = "운영 조치";
    /** 운영자 경로의 담당자 변경 이력 사유 (정책 10.6 제8항) */
    protected static final String OPERATOR_ACTION_REASON = "운영자 조치";

    @Autowired
    protected SecretCipher secretCipher;

    @Autowired
    protected RecoveryCodeRepository recoveryCodeRepository;

    @Autowired
    protected OperatorActionService actionService;

    protected long op1;
    protected long op0;
    protected long op2;
    protected byte[] op1Secret;
    protected byte[] op2Secret;
    /** op1의 복구 코드. 같은 구간의 일회용 코드는 한 번만 쓸 수 있으므로 동시 실행 테스트의 두 번째 재확인에 쓴다 */
    protected List<String> op1RecoveryCodes;

    private Cookie op1Cached;

    @BeforeEach
    void setUpActionOperators() throws Exception {
        op1Cached = null;
        op1 = createOperator(OP1, "운영자1");
        op1Secret = Totp.newSecret();
        op1RecoveryCodes = RecoveryCodes.generate();
        turnOnTwoFactor(op1, op1Secret, op1RecoveryCodes);
        op0 = createOperator(OP0, "운영자0");
        op2 = createOperator(OP2, "운영자2");
        op2Secret = Totp.newSecret();
        turnOnTwoFactor(op2, op2Secret, RecoveryCodes.generate());
        // op1 확인 세션을 미리 연다. 요청 중에 세션을 만들면 시계가 한 구간 더 나아가 기한 경계 케이스의 시각이 어긋난다
        session(OP1);
    }

    // --- 픽스처 ---

    protected long createOperator(String email, String name) {
        long id = createUser(email, name, null);
        jdbcTemplate.update("UPDATE users SET role = 'OPERATOR' WHERE id = ?", id);
        return id;
    }

    /** 2단계 인증을 켠 상태로 DB를 바로 바꾼다(등록 API를 거치지 않는다). */
    protected void turnOnTwoFactor(long userId, byte[] secret, List<String> recoveryCodes) {
        jdbcTemplate.update("UPDATE users SET totp_secret = ?, totp_enabled_at = ?, totp_last_step = NULL WHERE id = ?",
                secretCipher.encrypt(secret), Timestamp.from(clock.instant()), userId);
        recoveryCodeRepository.saveAllAndFlush(recoveryCodes.stream()
                .map(code -> new RecoveryCode(userId, RecoveryCodes.hash(code)))
                .toList());
    }

    /** 이메일 인증을 마치지 않은 계정을 DB에 직접 만든다. */
    protected long createPendingUser(String email) {
        long id = createUser(email, "대기", null);
        jdbcTemplate.update("UPDATE users SET status = 'PENDING', email_verified_at = NULL WHERE id = ?", id);
        return id;
    }

    // --- 로그인 ---

    protected ResultActions loginMfa(Cookie partial, String code) throws Exception {
        return mockMvc.perform(MockMvcRequestBuilders.post("/api/v1/auth/login/mfa").with(csrf()).cookie(partial)
                .header(HttpHeaders.USER_AGENT, CHROME_WINDOWS)
                .contentType(MediaType.APPLICATION_JSON)
                .content(json("code", code)));
    }

    /** 비밀번호 확인만 마친(2단계 로그인 전) 세션 */
    protected Cookie partialSession(String email) throws Exception {
        return sessionCookie(login(email, PASSWORD).andExpect(status().isOk()).andReturn());
    }

    /** 2단계 인증이 켜진 사용자로 비밀번호와 일회용 코드를 거쳐 로그인한 세션. 코드는 다음 시간 구간의 것을 쓴다. */
    protected Cookie mfaSession(String email, byte[] secret) throws Exception {
        Cookie partial = partialSession(email);
        MvcResult done = loginMfa(partial, nextCode(secret)).andExpect(status().isOk()).andReturn();
        return sessionCookie(done);
    }

    protected Cookie op1Session() throws Exception {
        return mfaSession(OP1, op1Secret);
    }

    /** {@link GroupTestSupport}의 요청 도우미가 op1으로 부르면 op1 확인 세션을 쓴다. */
    @Override
    protected Cookie session(String email) throws Exception {
        if (OP1.equals(email)) {
            if (op1Cached == null) {
                op1Cached = op1Session();
            }
            return op1Cached;
        }
        return super.session(email);
    }

    protected Cookie op0Session() throws Exception {
        return sessionCookie(login(OP0, PASSWORD).andExpect(status().isOk()).andReturn());
    }

    /** 지금 허용 구간(앞뒤 한 구간 포함)의 어느 코드와도 다른 6자리 코드 */
    protected String wrongCode(byte[] secret) {
        long step = Totp.stepAt(clock.instant());
        Set<String> valid = Set.of(
                Totp.codeAt(secret, step - 1), Totp.codeAt(secret, step), Totp.codeAt(secret, step + 1));
        for (int i = 0; ; i++) {
            String candidate = String.format("%06d", i);
            if (!valid.contains(candidate)) {
                return candidate;
            }
        }
    }

    /** 세션이 살아 있는지 (내 정보 조회가 200인지) */
    protected boolean alive(Cookie session) throws Exception {
        return me(session).andReturn().getResponse().getStatus() == 200;
    }

    // --- 요청 본문 ---

    protected static String actionBody(String reason, String code) {
        StringBuilder out = new StringBuilder("{");
        out.append("\"reason\":").append(quote(reason));
        if (code != null) {
            out.append(",\"reauth\":").append(json("code", code));
        }
        return out.append('}').toString();
    }

    /** 올바른 요청(op1의 다음 구간 코드). 부를 때마다 시계가 한 구간 나아간다. */
    protected String validBody() {
        return actionBody(REASON, nextCode(op1Secret));
    }

    protected static String assigneeBody(Long userId, String reason, String code) {
        String rest = actionBody(reason, code).substring(1);
        return "{\"userId\":" + userId + "," + rest;
    }

    protected String validAssigneeBody(Long userId) {
        return assigneeBody(userId, REASON, nextCode(op1Secret));
    }

    /** 서비스 직접 호출용 요청 (op1의 다음 구간 코드) */
    protected OperatorDto.ActionReq validReq() {
        return new OperatorDto.ActionReq(REASON, new OperatorDto.ReauthCode(nextCode(op1Secret)));
    }

    /** 서비스 직접 호출용 요청 (op1의 복구 코드로 재확인) */
    protected OperatorDto.ActionReq recoveryReq(int index) {
        return new OperatorDto.ActionReq(REASON, new OperatorDto.ReauthCode(op1RecoveryCodes.get(index)));
    }

    /**
     * 다음 {@link #validBody()}가 시계를 정확히 {@code at}에 두게 한다(기한 경계 케이스). 시계를 멀리 옮기면 op1 세션이 만료되므로
     * {@code at} 두 구간 전으로 옮겨 다시 로그인하고(한 구간 진행), 요청 본문이 나머지 한 구간을 진행한다.
     */
    protected void requestAt(Instant at) throws Exception {
        moveTo(at.minusSeconds(2L * Totp.PERIOD_SECONDS));
        op1Cached = null;
        session(OP1);
        assertThat(clock.instant()).isEqualTo(at.minusSeconds(Totp.PERIOD_SECONDS));
    }

    protected OperatorDto.AssigneeReq validAssigneeReq(Long userId) {
        return new OperatorDto.AssigneeReq(userId, REASON, new OperatorDto.ReauthCode(nextCode(op1Secret)));
    }

    // --- 경로 (C1~C7) ---

    protected static String groupRestoreUrl(long groupId) {
        return "/api/v1/operator/groups/" + groupId + "/restore";
    }

    protected static String spaceRestoreUrl(long spaceId) {
        return "/api/v1/operator/spaces/" + spaceId + "/restore";
    }

    protected static String cancellationUrl(long handoverId) {
        return "/api/v1/operator/handovers/" + handoverId + "/cancellation";
    }

    protected static String operatorAssigneeUrl(long spaceId) {
        return "/api/v1/operator/spaces/" + spaceId + "/assignee";
    }

    protected static String twoFactorResetUrl(long userId) {
        return "/api/v1/operator/users/" + userId + "/two-factor/reset";
    }

    protected static String suspensionUrl(long userId) {
        return "/api/v1/operator/users/" + userId + "/suspension";
    }

    protected static String releaseUrl(long userId) {
        return "/api/v1/operator/users/" + userId + "/suspension/release";
    }

    // --- 요청 (op1) ---

    protected ResultActions restoreGroup(long groupId) throws Exception {
        return post(groupRestoreUrl(groupId), OP1, validBody());
    }

    protected ResultActions restoreSpace(long spaceId) throws Exception {
        return post(spaceRestoreUrl(spaceId), OP1, validBody());
    }

    protected ResultActions cancelHandover(long handoverId) throws Exception {
        return post(cancellationUrl(handoverId), OP1, validBody());
    }

    protected ResultActions changeAssignee(long spaceId, Long userId) throws Exception {
        return put(operatorAssigneeUrl(spaceId), OP1, validAssigneeBody(userId));
    }

    protected ResultActions resetTwoFactor(long userId) throws Exception {
        return post(twoFactorResetUrl(userId), OP1, validBody());
    }

    protected ResultActions suspend(long userId) throws Exception {
        return post(suspensionUrl(userId), OP1, validBody());
    }

    protected ResultActions release(long userId) throws Exception {
        return post(releaseUrl(userId), OP1, validBody());
    }

    /** 운영자가 정지한다(성공해야 한다) */
    protected void suspendOk(long userId) throws Exception {
        suspend(userId).andExpect(status().isNoContent());
    }

    /** 정지 상태를 DB에 바로 만든다(정지 API를 거치지 않는다) */
    protected void suspendRow(long userId) {
        jdbcTemplate.update("UPDATE users SET suspended_at = ? WHERE id = ?", Timestamp.from(clock.instant()), userId);
    }

    // --- 보관 상태 ---

    /** 그룹·스페이스 행을 그 시각에 삭제한 것으로 바로 만든다(삭제 API의 부수 효과가 필요 없을 때) */
    protected void archiveGroupRow(long groupId, Instant at) {
        jdbcTemplate.update("UPDATE groups SET deleted_at = ? WHERE id = ?", Timestamp.from(at), groupId);
    }

    protected void archiveSpaceRow(long spaceId, Instant at) {
        jdbcTemplate.update("UPDATE space SET deleted_at = ? WHERE id = ?", Timestamp.from(at), spaceId);
    }

    protected Instant deletedAt(String table, long id) {
        Timestamp value = jdbcTemplate.queryForObject("SELECT deleted_at FROM " + table + " WHERE id = ?",
                Timestamp.class, id);
        return value == null ? null : value.toInstant();
    }

    protected boolean rowExists(String table, long id) {
        return count("SELECT count(*) FROM " + table + " WHERE id = ?", id) == 1;
    }

    // --- DB 확인 ---

    protected long operationLogCount() {
        return count("SELECT count(*) FROM operation_log");
    }

    protected long operationLogCount(String action) {
        return count("SELECT count(*) FROM operation_log WHERE action = ?", action);
    }

    /** 그 작업의 운영 기록이 한 행이고 대상·사유·운영자가 맞는지 확인한다. */
    protected void assertOperationLog(String action, String targetType, long targetId, String reason, long operatorId) {
        List<java.util.Map<String, Object>> rows = jdbcTemplate.queryForList(
                "SELECT operator_id, target_type, target_id, reason FROM operation_log WHERE action = ?", action);
        assertThat(rows).as("%s 운영 기록", action).hasSize(1);
        java.util.Map<String, Object> row = rows.getFirst();
        assertThat(((Number) row.get("operator_id")).longValue()).isEqualTo(operatorId);
        assertThat(row.get("target_type")).isEqualTo(targetType);
        assertThat(((Number) row.get("target_id")).longValue()).isEqualTo(targetId);
        assertThat(row.get("reason")).isEqualTo(reason);
    }

    protected long loginFailures(long userId) {
        String value = redis.opsForValue().get("auth:login-failures:" + userId);
        return value == null ? 0 : Long.parseLong(value);
    }

    protected boolean twoFactorEnabled(long userId) {
        return jdbcTemplate.queryForObject(
                "SELECT totp_enabled_at IS NOT NULL FROM users WHERE id = ?", Boolean.class, userId);
    }

    protected long liveRecoveryCodes(long userId) {
        return count("SELECT count(*) FROM recovery_code WHERE user_id = ? AND deleted_at IS NULL", userId);
    }

    protected Instant suspendedAt(long userId) {
        Timestamp value = jdbcTemplate.queryForObject("SELECT suspended_at FROM users WHERE id = ?",
                Timestamp.class, userId);
        return value == null ? null : value.toInstant();
    }

    protected String userStatus(long userId) {
        return jdbcTemplate.queryForObject("SELECT status FROM users WHERE id = ?", String.class, userId);
    }

    protected boolean isMember(long groupId, long userId) {
        return count("SELECT count(*) FROM group_member WHERE group_id = ? AND user_id = ?", groupId, userId) == 1;
    }

    protected String documentStatusOf(long spaceId, long authorId) {
        return jdbcTemplate.queryForObject("""
                SELECT status || ':' || coalesce(frozen_reason, '') FROM handover_document
                WHERE space_id = ? AND author_id = ? ORDER BY id DESC LIMIT 1""", String.class, spaceId, authorId);
    }

    /** 그 스페이스의 마지막 담당자 변경 이력 (type, from_user_id, to_user_id, actor_id, reason) */
    protected java.util.Map<String, Object> lastAssignmentChange(long spaceId) {
        return jdbcTemplate.queryForMap("""
                SELECT type, from_user_id, to_user_id, actor_id, reason FROM assignment_change
                WHERE space_id = ? ORDER BY id DESC LIMIT 1""", spaceId);
    }

    /**
     * 테이블에 INSERT를 거부하는 트리거를 잠시 건다 ({@link OperatorTestSupport#withFailingInsert}와 같음).
     */
    protected void withFailingInsert(String table, Runnable action) {
        jdbcTemplate.execute("""
                CREATE OR REPLACE FUNCTION test_fail_insert() RETURNS trigger LANGUAGE plpgsql AS $$
                BEGIN RAISE EXCEPTION 'injected failure'; END $$""");
        jdbcTemplate.execute("CREATE TRIGGER test_fail_insert BEFORE INSERT ON " + table
                + " FOR EACH ROW EXECUTE FUNCTION test_fail_insert()");
        try {
            action.run();
        } finally {
            jdbcTemplate.execute("DROP TRIGGER test_fail_insert ON " + table);
            jdbcTemplate.execute("DROP FUNCTION test_fail_insert()");
        }
    }

    /** 다른 트랜잭션이 행 잠금을 기다리고 있는지 (동시 실행 테스트에서 순서를 맞출 때) */
    protected boolean someoneWaitsForLock() {
        return count("SELECT count(*) FROM pg_stat_activity WHERE wait_event_type = 'Lock' AND datname = current_database()") > 0;
    }

    protected void awaitLockWaiter() throws InterruptedException {
        long deadline = System.currentTimeMillis() + 10_000;
        while (!someoneWaitsForLock()) {
            assertThat(System.currentTimeMillis()).as("잠금 대기가 생겨야 한다").isLessThan(deadline);
            Thread.sleep(20);
        }
    }

    // --- 응답 ---

    protected static String errorCode(Throwable e) {
        assertThat(e).isInstanceOf(BusinessException.class);
        return ((BusinessException) e).getErrorCode().name();
    }

    protected static String responseBody(ResultActions result) throws Exception {
        return result.andReturn().getResponse().getContentAsString();
    }

    protected static <T> T read(ResultActions result, String path) throws Exception {
        return JsonPath.read(responseBody(result), path);
    }

    private static String quote(String value) {
        return value == null ? "null" : "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
    }
}
