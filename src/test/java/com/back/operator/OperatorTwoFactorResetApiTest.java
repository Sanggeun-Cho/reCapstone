package com.back.operator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.back.auth.support.RecoveryCodes;
import com.back.auth.support.Totp;
import com.back.support.OperatorActionTestSupport;
import jakarta.mail.internet.MimeMessage;
import jakarta.servlet.http.Cookie;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

/**
 * 운영자의 2단계 인증 초기화 (TEST_SPEC 10장 OPS-145~149a, 정책 10.6 제6항·제7항, 10.2 제6항, 이슈 #44).
 */
class OperatorTwoFactorResetApiTest extends OperatorActionTestSupport {

    private static final String RESET_NOTICE = "2단계 인증을 초기화했습니다";

    private byte[] bobSecret;

    /** bob의 2단계 인증을 켠다(DB 직접) */
    private void bobTwoFactorOn() {
        bobSecret = Totp.newSecret();
        turnOnTwoFactor(bob, bobSecret, RecoveryCodes.generate());
    }

    private Map<String, Object> totpColumns(long userId) {
        return jdbcTemplate.queryForMap(
                "SELECT totp_secret, totp_enabled_at, totp_last_step FROM users WHERE id = ?", userId);
    }

    private ResultActions addOperatorAs(Cookie session, byte[] secret) throws Exception {
        String body = "{\"email\":\"new@ex.com\",\"name\":\"새 운영자\",\"reason\":\"야간 담당 추가\","
                + "\"reauth\":" + json("code", nextCode(secret)) + "}";
        return mockMvc.perform(MockMvcRequestBuilders.post("/api/v1/operator/operators").with(csrf()).cookie(session)
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    @Test
    @DisplayName("OPS-145: bob(2단계 인증 켜짐, 세션 2개)을 초기화하면 204. TOTP 열 NULL, 복구 코드 무효, 두 세션 401, 안내 메일 1통, 비밀번호만으로 로그인, 운영 기록, 앱 안 알림 없음")
    void resetUserTwoFactor() throws Exception {
        // 근거: 정책 10.6 제6항, 이슈 #44 "2단계 인증 초기화 후"
        // given
        bobTwoFactorOn();
        Cookie first = mfaSession(BOB, bobSecret);
        Cookie second = mfaSession(BOB, bobSecret);
        greenMail.purgeEmailFromAllMailboxes();

        // when
        resetTwoFactor(bob).andExpect(status().isNoContent());

        // then
        assertThat(twoFactorEnabled(bob)).isFalse();
        assertThat(totpColumns(bob)).containsEntry("totp_secret", null).containsEntry("totp_enabled_at", null)
                .containsEntry("totp_last_step", null);
        assertThat(liveRecoveryCodes(bob)).isZero();
        me(first).andExpect(status().isUnauthorized());
        me(second).andExpect(status().isUnauthorized());
        List<MimeMessage> mails = mailsTo(BOB);
        assertThat(mails).hasSize(1);
        assertThat(mailBody(mails.getFirst())).contains(RESET_NOTICE).doesNotContain("운영자1");
        login(BOB, PASSWORD).andExpect(status().isOk()).andExpect(jsonPath("$.mfaRequired").value(false));
        assertOperationLog("TWO_FACTOR_RESET", "USER", bob, REASON, op1);
        assertThat(notificationRows(bob)).isZero();
    }

    @Test
    @DisplayName("OPS-146: 알림 메일을 끈 bob도 보안 안내 메일 1통을 받는다")
    void noticeIgnoresMailSetting() throws Exception {
        // 근거: 이슈 #44 (보안 안내는 알림 메일 설정과 무관, 정책 11.3 제3항 취지)
        // given
        bobTwoFactorOn();
        setMailEnabled(bob, false);

        // when
        resetTwoFactor(bob).andExpect(status().isNoContent());

        // then
        assertThat(mailsTo(BOB)).hasSize(1);
    }

    @Test
    @DisplayName("OPS-146: 정지된 bob도 보안 안내 메일 1통을 받는다")
    void noticeIgnoresSuspension() throws Exception {
        // 근거: 이슈 #44 (보안 안내는 정지와 무관)
        // given
        bobTwoFactorOn();
        suspendRow(bob);

        // when
        resetTwoFactor(bob).andExpect(status().isNoContent());

        // then
        assertThat(mailsTo(BOB)).hasSize(1);
        assertThat(twoFactorEnabled(bob)).isFalse();
    }

    @Test
    @DisplayName("OPS-147: 다른 운영자 op2를 초기화하면 204, op2 세션 401. op2는 다시 로그인해 등록 전까지 운영자 API 403, 재등록 뒤 201")
    void resetAnotherOperator() throws Exception {
        // 근거: 정책 10.6 제6항, 10.2 제2항·제3항
        // given
        Cookie op2Old = mfaSession(OP2, op2Secret);

        // when
        resetTwoFactor(op2).andExpect(status().isNoContent());

        // then
        me(op2Old).andExpect(status().isUnauthorized());
        ResultActions relogin = login(OP2, PASSWORD).andExpect(status().isOk())
                .andExpect(jsonPath("$.twoFactorSetupRequired").value(true));
        Cookie op2New = sessionCookie(relogin.andReturn());
        addOperatorAs(op2New, op2Secret).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("OPERATOR_TWO_FACTOR_REQUIRED"));
        RenewedTwoFactor again = enableTwoFactorAsOperator(op2New);
        addOperatorAs(again.session(), again.twoFactor().secret()).andExpect(status().isCreated());
    }

    @Test
    @DisplayName("OPS-148: op1이 자기 계정을 초기화하면 409 OPERATOR_SELF_TARGET, 2단계 인증 그대로")
    void cannotResetSelf() throws Exception {
        // 근거: 정책 10.6 제7항
        // when / then
        resetTwoFactor(op1).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("OPERATOR_SELF_TARGET"));
        assertThat(twoFactorEnabled(op1)).isTrue();
        assertThat(operationLogCount()).isZero();
    }

    @Test
    @DisplayName("OPS-149: 2단계 인증이 꺼진 dave / 등록만 하고 켜지 않은 dave / 인증 대기 계정은 409 TWO_FACTOR_NOT_ENABLED, 탈퇴한 mallory는 404")
    void targetsWithoutTwoFactor() throws Exception {
        // 근거: 이슈 #44 "2단계 인증이 꺼진 대상", "409 검사 순서" C5
        // given
        long pending = createPendingUser("pending@example.com");

        // when / then
        resetTwoFactor(dave).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("TWO_FACTOR_NOT_ENABLED"));
        post("/api/v1/users/me/2fa/setup", DAVE, null).andExpect(status().isOk());
        resetTwoFactor(dave).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("TWO_FACTOR_NOT_ENABLED"));
        resetTwoFactor(pending).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("TWO_FACTOR_NOT_ENABLED"));
        withdraw(MALLORY).andExpect(status().is2xxSuccessful());
        resetTwoFactor(mallory).andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("NOT_FOUND"));
        assertThat(operationLogCount()).isZero();
    }

    @Test
    @DisplayName("OPS-149a: 로그인 1단계만 마친 bob 세션은 초기화 뒤 초기화 전에 받은 올바른 코드로도 401 MFA_SESSION_EXPIRED, 로그인되지 않음")
    void pendingMfaSessionCannotFinishAfterReset() throws Exception {
        // 근거: 이슈 #44 "2단계 로그인 중인 세션"
        // given
        bobTwoFactorOn();
        Cookie partial = partialSession(BOB);
        String codeBeforeReset = currentCode(bobSecret);

        // when
        resetTwoFactor(bob).andExpect(status().isNoContent());

        // then
        loginMfa(partial, codeBeforeReset).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("MFA_SESSION_EXPIRED"));
        me(partial).andExpect(status().isUnauthorized());
    }
}
