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
import com.jayway.jsonpath.JsonPath;
import jakarta.servlet.http.Cookie;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

/**
 * 운영자 테스트 베이스 (TEST_SPEC 10장). 그룹 픽스처(alice, bob, G, S …)에 운영자 두 명을 더한다.
 * 운영 조회가 인계·대화 기록을 함께 보므로 인계·챗봇 도우미가 있는 {@link ChatTestSupport}를 잇는다.
 * <ul>
 *   <li>{@code op1}: 운영자, 2단계 인증 켜짐. 비밀키는 {@link #op1Secret}, 복구 코드는 {@link #op1RecoveryCodes}</li>
 *   <li>{@code op0}: 운영자, 2단계 인증 꺼짐</li>
 * </ul>
 * 운영자는 첫 운영자 생성 경로를 거치지 않고 DB에 직접 만든다(역할 열과 2단계 인증 열을 SQL로 채운다).
 */
public abstract class OperatorTestSupport extends ChatTestSupport {

    protected static final String OP1 = "op1@example.com";
    protected static final String OP0 = "op0@example.com";
    protected static final String NEW_OP = "new@ex.com";
    protected static final String OPERATORS = "/api/v1/operator/operators";

    @Autowired
    protected SecretCipher secretCipher;

    @Autowired
    protected RecoveryCodeRepository recoveryCodeRepository;

    protected long op1;
    protected long op0;
    protected byte[] op1Secret;
    protected List<String> op1RecoveryCodes;

    private Cookie op1Cached;

    @BeforeEach
    void setUpOperators() {
        op1Cached = null;
        op1 = createOperator(OP1, "운영자1");
        op1Secret = Totp.newSecret();
        op1RecoveryCodes = RecoveryCodes.generate();
        turnOnTwoFactor(op1, op1Secret, op1RecoveryCodes);
        op0 = createOperator(OP0, "운영자0");
    }

    // --- 픽스처 ---

    /** 활성 운영자를 DB에 직접 만든다. 2단계 인증은 꺼져 있다. */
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

    // --- 로그인 ---

    protected ResultActions loginMfa(Cookie partial, String code) throws Exception {
        return mockMvc.perform(MockMvcRequestBuilders.post("/api/v1/auth/login/mfa").with(csrf()).cookie(partial)
                .header(HttpHeaders.USER_AGENT, CHROME_WINDOWS)
                .contentType(MediaType.APPLICATION_JSON)
                .content(json("code", code)));
    }

    /** 2단계 인증이 켜진 사용자로 비밀번호와 일회용 코드를 거쳐 로그인한 세션. 코드는 다음 시간 구간의 것을 쓴다. */
    protected Cookie mfaSession(String email, byte[] secret) throws Exception {
        Cookie partial = sessionCookie(login(email, PASSWORD).andExpect(status().isOk()).andReturn());
        MvcResult done = loginMfa(partial, nextCode(secret)).andExpect(status().isOk()).andReturn();
        return sessionCookie(done);
    }

    /** "op1 확인 세션": op1이 로그인과 2단계 로그인(일회용 코드)을 마친 세션 */
    protected Cookie op1Session() throws Exception {
        return mfaSession(OP1, op1Secret);
    }

    /** {@link GroupTestSupport}의 요청 도우미가 op1으로 부르면 op1 확인 세션을 쓴다(op1은 비밀번호만으로 로그인을 마칠 수 없다). */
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

    /**
     * op1이 다시 로그인한다. 세션의 절대 만료가 테스트 시계를 따르므로 시계를 크게 넘긴 뒤에 쓴다.
     * 로그인 코드 때문에 시계가 한 구간(30초) 더 간다.
     */
    protected void reloginOp1() throws Exception {
        op1Cached = null;
        session(OP1);
    }

    /** op0(2단계 인증 꺼짐)이 비밀번호로만 로그인한 세션 */
    protected Cookie op0Session() throws Exception {
        return sessionCookie(login(OP0, PASSWORD).andExpect(status().isOk()).andReturn());
    }

    /** 지금 허용 구간(앞뒤 한 구간 포함)의 어느 코드와도 다른 6자리 코드 */
    protected String wrongCode(byte[] secret) {
        long step = Totp.stepAt(clock.instant());
        java.util.Set<String> valid = java.util.Set.of(
                Totp.codeAt(secret, step - 1), Totp.codeAt(secret, step), Totp.codeAt(secret, step + 1));
        for (int i = 0; ; i++) {
            String candidate = String.format("%06d", i);
            if (!valid.contains(candidate)) {
                return candidate;
            }
        }
    }

    // --- 운영자 추가 ---

    protected static String addBody(String email, String name, String reason, String code) {
        String reauth = code == null ? "" : ",\"reauth\":" + json("code", code);
        return "{\"email\":" + quote(email) + ",\"name\":" + quote(name) + ",\"reason\":" + quote(reason) + reauth + "}";
    }

    /** 올바른 운영자 추가 요청 (재확인 코드는 다음 시간 구간의 op1 코드) */
    protected String validAddBody() {
        return addBody(NEW_OP, "새 운영자", "야간 담당 추가", nextCode(op1Secret));
    }

    protected ResultActions addOperator(Cookie session, String body) throws Exception {
        return mockMvc.perform(MockMvcRequestBuilders.post(OPERATORS).with(csrf()).cookie(session)
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    protected ResultActions setupOperator(String token, String newPassword) throws Exception {
        return mockMvc.perform(MockMvcRequestBuilders.post("/api/v1/auth/operator-setup").with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(json("token", token, "newPassword", newPassword)));
    }

    // --- 조회 ---

    protected long operatorCount() {
        return count("SELECT count(*) FROM users WHERE role = 'OPERATOR' AND deleted_at IS NULL");
    }

    protected long operationLogCount() {
        return count("SELECT count(*) FROM operation_log");
    }

    protected String roleOf(long userId) {
        return jdbcTemplate.queryForObject("SELECT role FROM users WHERE id = ?", String.class, userId);
    }

    protected Long userIdByEmail(String email) {
        List<Long> ids = jdbcTemplate.queryForList(
                "SELECT id FROM users WHERE email = ? AND deleted_at IS NULL", Long.class, email);
        return ids.isEmpty() ? null : ids.getFirst();
    }

    /** Redis에 남은 로그인 실패 횟수 (없으면 0) */
    protected long loginFailures(long userId) {
        String value = redis.opsForValue().get("auth:login-failures:" + userId);
        return value == null ? 0 : Long.parseLong(value);
    }

    protected boolean twoFactorEnabled(long userId) {
        return jdbcTemplate.queryForObject(
                "SELECT totp_enabled_at IS NOT NULL FROM users WHERE id = ?", Boolean.class, userId);
    }

    /** 운영 기록을 SQL로 직접 넣는다. */
    protected void insertOperationLog(long operatorId, String targetType, long targetId, Instant at) {
        insertOperationLog(operatorId, "OPERATOR_ADDED", targetType, targetId, at);
    }

    /** 작업 종류를 지정해 운영 기록을 SQL로 직접 넣는다. */
    protected void insertOperationLog(long operatorId, String action, String targetType, long targetId, Instant at) {
        jdbcTemplate.update("""
                INSERT INTO operation_log (operator_id, action, target_type, target_id, reason, occurred_at)
                VALUES (?, ?, ?, ?, '테스트', ?)""", operatorId, action, targetType, targetId, Timestamp.from(at));
    }

    /**
     * 테이블에 INSERT를 거부하는 트리거를 잠시 건다. 장애를 넣는 대역 대신 쓴다(대역 빈을 바꾸면 컨텍스트를 새로 띄워야 한다).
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

    /**
     * 형식이 올바르고 길이가 {@code length}인 이메일. 로컬 부분은 64자 제한이 있으므로 도메인 라벨(60자 이하)로 길이를 채운다.
     */
    public static String emailOfLength(int length) {
        StringBuilder domain = new StringBuilder("example.com");
        int remaining = length - "a@".length() - domain.length();
        char label = 'b';
        while (remaining > 0) {
            int size = Math.min(60, remaining - 1);
            domain.insert(0, String.valueOf(label++).repeat(size) + ".");
            remaining -= size + 1;
        }
        String email = "a@" + domain;
        assertThat(email).hasSize(length);
        return email;
    }

    protected static String errorCode(Throwable e) {
        assertThat(e).isInstanceOf(BusinessException.class);
        return ((BusinessException) e).getErrorCode().name();
    }

    protected static String code(ResultActions result) throws Exception {
        return read(result, "$.code");
    }

    protected static String body(ResultActions result) throws Exception {
        return result.andReturn().getResponse().getContentAsString();
    }

    protected static <T> T read(ResultActions result, String path) throws Exception {
        return JsonPath.read(body(result), path);
    }

    private static String quote(String value) {
        return value == null ? "null" : "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
    }
}
