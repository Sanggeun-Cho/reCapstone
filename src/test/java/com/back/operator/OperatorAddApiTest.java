package com.back.operator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.back.support.OperatorTestSupport;
import com.back.user.domain.User;
import jakarta.mail.internet.MimeMessage;
import jakarta.servlet.http.Cookie;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

/**
 * 운영자 추가와 비밀번호 설정 (TEST_SPEC OPS-40~50, 정책 10.3).
 */
class OperatorAddApiTest extends OperatorTestSupport {

    /** 비밀번호 최소 길이(8자) 경계값 */
    private static final String SETUP_PASSWORD = "setup-p1";

    private Cookie op1Cookie;

    @BeforeEach
    void loginOp1() throws Exception {
        op1Cookie = session(OP1);
    }

    @Test
    @DisplayName("OPS-40: 운영자를 추가하면 인증 대기 운영자를 만들고, 설정 링크 메일과 운영 기록을 남긴다")
    void addOperator() throws Exception {
        ResultActions result = addOperator(op1Cookie, addBody("New@Ex.com ", " 새 운영자 ", "야간 담당 추가", nextCode(op1Secret)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").isNumber())
                .andExpect(jsonPath("$.email").value(NEW_OP))
                .andExpect(jsonPath("$.name").value("새 운영자"))
                .andExpect(jsonPath("$.role").value("OPERATOR"))
                .andExpect(jsonPath("$.status").value("PENDING"));
        long id = ((Number) read(result, "$.id")).longValue();
        Instant now = clock.instant();

        List<MimeMessage> mails = mailsTo(NEW_OP);
        assertThat(mails).hasSize(1);
        assertThat(mailBody(mails.getFirst()))
                .contains("/operator-setup?token=")
                .contains("24시간 동안 한 번만 쓸 수 있습니다");

        Map<String, Object> log = jdbcTemplate.queryForMap("SELECT * FROM operation_log");
        assertThat(log.get("action")).isEqualTo("OPERATOR_ADDED");
        assertThat(((Number) log.get("operator_id")).longValue()).isEqualTo(op1);
        assertThat(log.get("target_type")).isEqualTo("USER");
        assertThat(((Number) log.get("target_id")).longValue()).isEqualTo(id);
        assertThat(log.get("reason")).isEqualTo("야간 담당 추가");
        assertThat(((Timestamp) log.get("occurred_at")).toInstant()).isEqualTo(now);
    }

    @Test
    @DisplayName("OPS-41: 설정 링크로 비밀번호를 정하면 활성이 되고 잠금이 풀리며, 로그인하면 2단계 인증 등록을 요구한다")
    void setupActivates() throws Exception {
        long id = addOk(NEW_OP, "새 운영자");
        String token = lastMailToken(NEW_OP);
        for (int i = 1; i <= 4; i++) {
            login(NEW_OP, "wrong-password").andExpect(status().isUnauthorized());
        }
        login(NEW_OP, "wrong-password").andExpect(status().isLocked()).andExpect(jsonPath("$.code").value("ACCOUNT_LOCKED"));

        setupOperator(token, SETUP_PASSWORD).andExpect(status().isNoContent());

        assertThat(jdbcTemplate.queryForObject("SELECT status FROM users WHERE id = ?", String.class, id))
                .isEqualTo("ACTIVE");
        assertThat(jdbcTemplate.queryForObject("SELECT email_verified_at FROM users WHERE id = ?", Timestamp.class, id)
                .toInstant()).isEqualTo(clock.instant());
        login(NEW_OP, SETUP_PASSWORD)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.twoFactorSetupRequired").value(true))
                .andExpect(jsonPath("$.user.role").value("OPERATOR"));
    }

    @Test
    @DisplayName("OPS-42: 쓴 토큰·없는 토큰은 INVALID_TOKEN, 토큰이 없거나 공백이면 INVALID_INPUT이다")
    void invalidTokens() throws Exception {
        addOk(NEW_OP, "새 운영자");
        String token = lastMailToken(NEW_OP);
        setupOperator(token, SETUP_PASSWORD).andExpect(status().isNoContent());

        expectCode(setupOperator(token, SETUP_PASSWORD), 400, "INVALID_TOKEN");
        expectCode(setupOperator("no-such-token", SETUP_PASSWORD), 400, "INVALID_TOKEN");
        expectCode(mockMvc.perform(MockMvcRequestBuilders.post("/api/v1/auth/operator-setup").with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(json("newPassword", SETUP_PASSWORD))), 400, "INVALID_INPUT");
        expectCode(setupOperator("   ", SETUP_PASSWORD), 400, "INVALID_INPUT");
    }

    @Test
    @DisplayName("OPS-43: 설정 링크는 24시간 − 1초까지 쓸 수 있고 정확히 24시간이면 INVALID_TOKEN이다")
    void setupExpiry() throws Exception {
        addOk(NEW_OP, "새 운영자");
        Instant firstAt = clock.instant();
        String first = lastMailToken(NEW_OP);
        addOk("new2@ex.com", "새 운영자2");
        Instant secondAt = clock.instant();
        String second = lastMailToken("new2@ex.com");

        clock.advance(Duration.between(clock.instant(), firstAt.plus(Duration.ofHours(24)).minusSeconds(1)));
        setupOperator(first, SETUP_PASSWORD).andExpect(status().isNoContent());

        clock.advance(Duration.between(clock.instant(), secondAt.plus(Duration.ofHours(24))));
        expectCode(setupOperator(second, SETUP_PASSWORD), 400, "INVALID_TOKEN");
    }

    @Test
    @DisplayName("OPS-44: 새 비밀번호 7자·65자는 INVALID_INPUT이고 토큰을 쓰지 않으며, 64자는 성공한다")
    void setupPasswordLength() throws Exception {
        addOk(NEW_OP, "새 운영자");
        String token = lastMailToken(NEW_OP);

        expectCode(setupOperator(token, "a".repeat(7)), 400, "INVALID_INPUT");
        expectCode(setupOperator(token, "a".repeat(65)), 400, "INVALID_INPUT");
        setupOperator(token, "a".repeat(64)).andExpect(status().isNoContent());
    }

    @Test
    @DisplayName("OPS-45: 설정 전에 같은 이메일로 다시 추가하면 이전 대기 계정을 치우고 새로 만들며, 새 계정 기한으로 설정한다")
    void reAddWhilePending() throws Exception {
        long a = addOk(NEW_OP, "새 운영자");
        String t1 = lastMailToken(NEW_OP);
        clock.advance(Duration.ofHours(23));

        ResultActions again = addOperator(op1Cookie, addBody(NEW_OP, "다른 이름", "메일 분실", nextCode(op1Secret)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value("다른 이름"));
        long b = ((Number) read(again, "$.id")).longValue();
        assertThat(b).isNotEqualTo(a);
        assertThat(deleted(a)).isTrue();
        assertThat(mailsTo(NEW_OP)).hasSize(2);
        String t2 = lastMailToken(NEW_OP);

        expectCode(setupOperator(t1, SETUP_PASSWORD), 400, "INVALID_TOKEN");
        clock.advance(Duration.ofHours(2));
        setupOperator(t2, SETUP_PASSWORD).andExpect(status().isNoContent());

        assertThat(jdbcTemplate.queryForObject("SELECT status FROM users WHERE id = ?", String.class, b))
                .isEqualTo("ACTIVE");
        assertThat(jdbcTemplate.queryForList(
                "SELECT target_id FROM operation_log WHERE action = 'OPERATOR_ADDED' ORDER BY id", Long.class))
                .containsExactly(a, b);
    }

    @Test
    @DisplayName("OPS-46: 기한이 지난 대기 운영자와 같은 이메일로 다시 추가하면 새 계정을 만들고 옛 토큰은 쓸 수 없다")
    void reAddAfterExpiry() throws Exception {
        long old = addOk(NEW_OP, "새 운영자");
        String oldToken = lastMailToken(NEW_OP);
        clock.advance(Duration.ofHours(24));

        long renewed = addOk(NEW_OP, "새 운영자");

        assertThat(renewed).isNotEqualTo(old);
        assertThat(deleted(old)).isTrue();
        expectCode(setupOperator(oldToken, SETUP_PASSWORD), 400, "INVALID_TOKEN");
    }

    @Test
    @DisplayName("OPS-47: 재확인 값이 없거나 비었거나 틀리면 REAUTH_FAILED이고 틀린 코드만 실패 횟수에 들어가며, 5회째 잠긴다")
    void reauthRequired() throws Exception {
        String wrong = wrongCode(op1Secret);

        expectCode(addOperator(op1Cookie, addBody(NEW_OP, "새 운영자", "사유", null)), 400, "REAUTH_FAILED");
        expectCode(addOperator(op1Cookie, addBody(NEW_OP, "새 운영자", "사유", "")), 400, "REAUTH_FAILED");
        assertThat(loginFailures(op1)).isZero();
        expectCode(addOperator(op1Cookie, addBody(NEW_OP, "새 운영자", "사유", wrong)), 400, "REAUTH_FAILED");
        assertThat(loginFailures(op1)).isEqualTo(1);
        assertNothingAdded();

        for (int i = 2; i <= 4; i++) {
            expectCode(addOperator(op1Cookie, addBody(NEW_OP, "새 운영자", "사유", wrong)), 400, "REAUTH_FAILED");
        }
        expectCode(addOperator(op1Cookie, addBody(NEW_OP, "새 운영자", "사유", wrong)), 423, "ACCOUNT_LOCKED");
        assertNothingAdded();
    }

    @Test
    @DisplayName("OPS-48: 활성 이용자·다른 운영자·기한 안의 인증 대기 이용자가 쓰는 이메일이면 OPERATOR_EMAIL_IN_USE다")
    void emailInUse() throws Exception {
        long pending = userRepository.saveAndFlush(
                User.pending("pending@ex.com", passwordEncoder.encode("x-password"), "대기", null)).getId();

        for (String email : List.of(BOB, OP0, "pending@ex.com")) {
            expectCode(addOperator(op1Cookie, addBody(email, "새 운영자", "사유", nextCode(op1Secret))), 409,
                    "OPERATOR_EMAIL_IN_USE");
        }
        assertThat(roleOf(bob)).isEqualTo("USER");
        assertThat(roleOf(pending)).isEqualTo("USER");
        assertThat(deleted(pending)).isFalse();
        assertThat(operatorCount()).isEqualTo(2);
        assertThat(operationLogCount()).isZero();
        assertThat(greenMail.getReceivedMessages()).isEmpty();
    }

    @Test
    @DisplayName("OPS-49: 이메일·이름·사유 검증과 경계값(이메일 254자, 이름 50자, 사유 500자는 성공)")
    void inputValidation() throws Exception {
        List<String> invalid = List.of(
                addBody(null, "새 운영자", "사유", "000000"),
                addBody("not-an-email", "새 운영자", "사유", "000000"),
                addBody(emailOfLength(255), "새 운영자", "사유", "000000"),
                addBody(NEW_OP, "   ", "사유", "000000"),
                addBody(NEW_OP, "가".repeat(51), "사유", "000000"),
                addBody(NEW_OP, "새 운영자", null, "000000"),
                addBody(NEW_OP, "새 운영자", "   ", "000000"),
                addBody(NEW_OP, "새 운영자", "가".repeat(501), "000000"));
        for (String body : invalid) {
            expectCode(addOperator(op1Cookie, body), 400, "INVALID_INPUT");
        }
        assertThat(loginFailures(op1)).isZero();

        addOperator(op1Cookie, addBody(emailOfLength(254), "가".repeat(50), "가".repeat(500), nextCode(op1Secret)))
                .andExpect(status().isCreated());
    }

    @Test
    @DisplayName("OPS-50: 인증 대기 운영자에게 가입 인증 메일을 다시 보내지 않고, 가입 인증·비밀번호 재설정 토큰과 설정 토큰은 서로 쓸 수 없다")
    void tokensDoNotCross() throws Exception {
        addOk(NEW_OP, "새 운영자");
        String setupToken = lastMailToken(NEW_OP);

        mockMvc.perform(MockMvcRequestBuilders.post("/api/v1/auth/email-verification/resend").with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content(json("email", NEW_OP)))
                .andExpect(status().isAccepted());
        assertThat(mailsTo(NEW_OP)).hasSize(1);

        expectCode(mockMvc.perform(MockMvcRequestBuilders.post("/api/v1/auth/email-verification").with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(json("token", setupToken))), 400, "INVALID_TOKEN");
        setupOperator(setupToken, SETUP_PASSWORD).andExpect(status().isNoContent());

        mockMvc.perform(MockMvcRequestBuilders.post("/api/v1/auth/password-reset").with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content(json("email", BOB)))
                .andExpect(status().isAccepted());
        String resetToken = lastMailToken(BOB);
        expectCode(setupOperator(resetToken, SETUP_PASSWORD), 400, "INVALID_TOKEN");
        mockMvc.perform(MockMvcRequestBuilders.post("/api/v1/auth/password-reset/confirm").with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content(json("token", resetToken, "newPassword", "bob-new-pass-1")))
                .andExpect(status().isNoContent());
    }

    private long addOk(String email, String name) throws Exception {
        ResultActions result = addOperator(op1Cookie, addBody(email, name, "야간 담당 추가", nextCode(op1Secret)))
                .andExpect(status().isCreated());
        return ((Number) read(result, "$.id")).longValue();
    }

    private boolean deleted(long userId) {
        return jdbcTemplate.queryForObject("SELECT deleted_at IS NOT NULL FROM users WHERE id = ?", Boolean.class, userId);
    }

    private void assertNothingAdded() {
        assertThat(userIdByEmail(NEW_OP)).isNull();
        assertThat(operationLogCount()).isZero();
        assertThat(mailsTo(NEW_OP)).isEmpty();
    }

    private static void expectCode(ResultActions result, int status, String code) throws Exception {
        result.andExpect(status().is(status)).andExpect(jsonPath("$.code").value(code));
    }
}
