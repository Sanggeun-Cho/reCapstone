package com.back.operator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.back.support.OperatorTestSupport;
import com.jayway.jsonpath.JsonPath;
import jakarta.servlet.http.Cookie;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * 운영자 로그인과 2단계 인증 강제 (TEST_SPEC OPS-10~25, 정책 10.2).
 */
class OperatorLoginApiTest extends OperatorTestSupport {

    @Test
    @DisplayName("OPS-10: 2단계 인증이 꺼진 운영자가 로그인하면 등록이 필요하다고 알려 주고 세션을 만든다")
    void operatorWithoutTwoFactorLogsIn() throws Exception {
        MvcResult result = login(OP0, PASSWORD)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mfaRequired").value(false))
                .andExpect(jsonPath("$.twoFactorSetupRequired").value(true))
                .andExpect(jsonPath("$.user.role").value("OPERATOR"))
                .andReturn();
        sessionCookie(result);
    }

    @Test
    @DisplayName("OPS-11: 등록 전 세션도 CSRF 토큰, 내 정보, 2단계 인증 등록 시작은 쓸 수 있다")
    void enrollmentAllowList() throws Exception {
        Cookie op0Cookie = op0Session();

        mockMvc.perform(MockMvcRequestBuilders.get("/api/v1/auth/csrf").cookie(op0Cookie)).andExpect(status().isOk());
        me(op0Cookie).andExpect(status().isOk()).andExpect(jsonPath("$.role").value("OPERATOR"));
        mockMvc.perform(MockMvcRequestBuilders.post("/api/v1/users/me/2fa/setup").with(csrf()).cookie(op0Cookie)).andExpect(status().isOk());
    }

    @Test
    @DisplayName("OPS-12: 등록 전 세션은 운영자 API와 그 밖의 기능(금지 기능 포함)을 모두 OPERATOR_TWO_FACTOR_REQUIRED로 거부한다")
    void enrollmentRequiredBeforeOtherFeatures() throws Exception {
        Cookie op0Cookie = op0Session();
        List<MockHttpServletRequestBuilder> requests = List.of(
                MockMvcRequestBuilders.post(OPERATORS).contentType(MediaType.APPLICATION_JSON).content(validAddBody()),
                MockMvcRequestBuilders.get("/api/v1/auth/sessions"),
                MockMvcRequestBuilders.put("/api/v1/users/me").contentType(MediaType.APPLICATION_JSON).content(json("name", "바뀐 이름")),
                MockMvcRequestBuilders.put("/api/v1/users/me/password").contentType(MediaType.APPLICATION_JSON)
                        .content(json("currentPassword", PASSWORD, "newPassword", "another-pass-9")),
                MockMvcRequestBuilders.post("/api/v1/groups").contentType(MediaType.APPLICATION_JSON).content(json("name", "운영그룹")),
                MockMvcRequestBuilders.post("/api/v1/users/me/withdrawal").contentType(MediaType.APPLICATION_JSON)
                        .content(json("password", PASSWORD)));

        for (MockHttpServletRequestBuilder request : requests) {
            mockMvc.perform(request.with(csrf()).cookie(op0Cookie))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("OPERATOR_TWO_FACTOR_REQUIRED"));
        }
        assertThat(userIdByEmail(NEW_OP)).isNull();
        assertThat(count("SELECT count(*) FROM groups WHERE name = '운영그룹'")).isZero();
        assertThat(userIdByEmail(OP0)).isEqualTo(op0);
    }

    @Test
    @DisplayName("OPS-13: 등록을 마치면 세션 ID가 바뀌고 다른 기기 세션은 끊기며, 새 세션으로 운영자 API를 쓴다")
    void enrollmentPromotesSession() throws Exception {
        Cookie deviceA = sessionCookie(login(OP0, PASSWORD, CHROME_WINDOWS).andExpect(status().isOk()).andReturn());
        Cookie deviceB = sessionCookie(login(OP0, PASSWORD, SAFARI_IPHONE).andExpect(status().isOk()).andReturn());
        byte[] secret = setup(deviceA);

        MvcResult enabled = mockMvc.perform(MockMvcRequestBuilders.post("/api/v1/users/me/2fa/enable").with(csrf()).cookie(deviceA)
                        .contentType(MediaType.APPLICATION_JSON).content(json("code", currentCode(secret))))
                .andExpect(status().isOk())
                .andReturn();
        List<String> recoveryCodes = JsonPath.read(enabled.getResponse().getContentAsString(), "$.recoveryCodes");
        assertThat(recoveryCodes).hasSize(10);
        Cookie renewed = sessionCookie(enabled);
        assertThat(sessionId(renewed)).isNotEqualTo(sessionId(deviceA));

        me(deviceA).andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
        me(deviceB).andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
        addOperator(renewed, addBody(NEW_OP, "새 운영자", "야간 담당 추가", nextCode(secret)))
                .andExpect(status().isCreated());
    }

    @Test
    @DisplayName("OPS-14: 틀린 코드로 등록하면 실패하고 세션은 그대로 등록 전 상태다")
    void wrongEnrollmentCode() throws Exception {
        Cookie op0Cookie = op0Session();
        byte[] secret = setup(op0Cookie);
        String wrong = wrongCode(secret);

        MvcResult result = mockMvc.perform(MockMvcRequestBuilders.post("/api/v1/users/me/2fa/enable").with(csrf()).cookie(op0Cookie)
                        .contentType(MediaType.APPLICATION_JSON).content(json("code", wrong)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("TWO_FACTOR_CODE_MISMATCH"))
                .andReturn();

        assertThat(result.getResponse().getCookie(SESSION_COOKIE)).as("세션 ID를 바꾸지 않음").isNull();
        assertThat(twoFactorEnabled(op0)).isFalse();
        addOperator(op0Cookie, validAddBody())
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("OPERATOR_TWO_FACTOR_REQUIRED"));
    }

    @Test
    @DisplayName("OPS-15: 2단계 인증이 켜진 운영자는 일회용 코드로 로그인을 마치면 운영자 API를 쓴다")
    void operatorTotpLogin() throws Exception {
        MvcResult first = login(OP1, PASSWORD)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mfaRequired").value(true))
                .andExpect(jsonPath("$.twoFactorSetupRequired").value(false))
                .andExpect(jsonPath("$.user").doesNotExist())
                .andReturn();

        MvcResult second = loginMfa(sessionCookie(first), nextCode(op1Secret))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mfaRequired").value(false))
                .andExpect(jsonPath("$.twoFactorSetupRequired").value(false))
                .andExpect(jsonPath("$.user.role").value("OPERATOR"))
                .andReturn();

        addOperator(sessionCookie(second), validAddBody()).andExpect(status().isCreated());
    }

    @Test
    @DisplayName("OPS-16: 복구 코드로 로그인을 마친 세션도 운영자 API를 쓴다")
    void operatorRecoveryCodeLogin() throws Exception {
        Cookie partial = sessionCookie(login(OP1, PASSWORD).andExpect(status().isOk()).andReturn());
        Cookie session = sessionCookie(loginMfa(partial, op1RecoveryCodes.getFirst())
                .andExpect(status().isOk()).andReturn());

        addOperator(session, validAddBody()).andExpect(status().isCreated());
    }

    @Test
    @DisplayName("OPS-17: 로그인 1단계만 마친 부분 인증 세션은 운영자 API에서 401이다")
    void partialSessionUnauthenticated() throws Exception {
        Cookie partial = sessionCookie(login(OP1, PASSWORD).andExpect(status().isOk()).andReturn());

        addOperator(partial, validAddBody())
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
    }

    @Test
    @DisplayName("OPS-18: 확인을 마친 세션 쿠키로 다른 운영자가 로그인해도 확인 표시가 넘어가지 않는다")
    void verifiedMarkNotInheritedByAnotherLogin() throws Exception {
        Cookie verified = op1Session();

        MvcResult relogin = login(OP0, PASSWORD, CHROME_WINDOWS, verified)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.twoFactorSetupRequired").value(true))
                .andReturn();

        mockMvc.perform(MockMvcRequestBuilders.put("/api/v1/users/me").with(csrf()).cookie(sessionCookie(relogin))
                        .contentType(MediaType.APPLICATION_JSON).content(json("name", "바뀐 이름")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("OPERATOR_TWO_FACTOR_REQUIRED"));
    }

    @Test
    @DisplayName("OPS-19: 확인을 마친 세션 쿠키로 로그인 1단계를 다시 하면 이전 인증이 남지 않는다")
    void previousAuthenticationClearedOnMfaStart() throws Exception {
        Cookie verified = op1Session();

        MvcResult first = login(OP1, PASSWORD, CHROME_WINDOWS, verified)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mfaRequired").value(true))
                .andReturn();

        addOperator(sessionCookie(first), validAddBody())
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
    }

    @Test
    @DisplayName("OPS-20: CSRF 토큰이 없으면 운영자 코드가 아니라 CSRF_INVALID로 거부한다(운영자 필터가 막을 요청도)")
    void csrfCheckedFirst() throws Exception {
        Cookie session = op1Session();
        Cookie enrollment = op0Session();

        mockMvc.perform(MockMvcRequestBuilders.post(OPERATORS).cookie(session)
                        .contentType(MediaType.APPLICATION_JSON).content(validAddBody()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("CSRF_INVALID"));
        // 운영자 필터라면 OPERATOR_NOT_ALLOWED·OPERATOR_TWO_FACTOR_REQUIRED를 낼 요청
        mockMvc.perform(MockMvcRequestBuilders.post("/api/v1/groups").cookie(session)
                        .contentType(MediaType.APPLICATION_JSON).content(json("name", "운영그룹")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("CSRF_INVALID"));
        mockMvc.perform(MockMvcRequestBuilders.post(OPERATORS).cookie(enrollment)
                        .contentType(MediaType.APPLICATION_JSON).content(validAddBody()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("CSRF_INVALID"));
    }

    @Test
    @DisplayName("OPS-21: 로그인 30일이 지난 운영자 세션은 운영자 검사보다 절대 수명이 먼저라 401이다")
    void absoluteTimeoutFirst() throws Exception {
        Cookie session = op1Session();
        Cookie other = op1Session();
        clock.advance(Duration.ofDays(30));

        me(session).andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
        // 운영자 필터라면 OPERATOR_NOT_ALLOWED를 낼 경로도 절대 수명이 먼저다
        mockMvc.perform(MockMvcRequestBuilders.get("/api/v1/groups/" + g).cookie(other))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
    }

    @Test
    @DisplayName("OPS-22: 등록 전 세션도 로그아웃할 수 있다")
    void logoutBeforeEnrollment() throws Exception {
        Cookie op0Cookie = op0Session();

        mockMvc.perform(MockMvcRequestBuilders.post("/api/v1/auth/logout").with(csrf()).cookie(op0Cookie)).andExpect(status().isNoContent());

        me(op0Cookie).andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
    }

    @Test
    @DisplayName("OPS-23: 이용자 로그인은 바뀌지 않는다(역할 USER, 등록 요구 없음, 그룹 생성 가능)")
    void userLoginUnchanged() throws Exception {
        MvcResult result = login(BOB, PASSWORD)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mfaRequired").value(false))
                .andExpect(jsonPath("$.twoFactorSetupRequired").value(false))
                .andExpect(jsonPath("$.user.role").value("USER"))
                .andReturn();

        mockMvc.perform(MockMvcRequestBuilders.post("/api/v1/groups").with(csrf()).cookie(sessionCookie(result))
                        .contentType(MediaType.APPLICATION_JSON).content(json("name", "밥의그룹")))
                .andExpect(status().isCreated());
    }

    @Test
    @DisplayName("OPS-24: 운영자도 이용자와 같은 로그인 잠금 규칙을 따른다")
    void operatorLockout() throws Exception {
        for (int i = 1; i <= 4; i++) {
            login(OP0, "wrong-password")
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"));
        }
        login(OP0, "wrong-password")
                .andExpect(status().isLocked())
                .andExpect(jsonPath("$.code").value("ACCOUNT_LOCKED"))
                .andExpect(jsonPath("$.unlockAt").value(clock.instant().plus(Duration.ofMinutes(15)).toString()));
    }

    @Test
    @DisplayName("OPS-25: 운영자가 비밀번호를 재설정하면 모든 세션이 끊기고 2단계 인증은 그대로다")
    void passwordResetKeepsTwoFactor() throws Exception {
        Cookie first = op1Session();
        Cookie second = op1Session();
        mockMvc.perform(MockMvcRequestBuilders.post("/api/v1/auth/password-reset").with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content(json("email", OP1)))
                .andExpect(status().isAccepted());
        String token = lastMailToken(OP1);

        mockMvc.perform(MockMvcRequestBuilders.post("/api/v1/auth/password-reset/confirm").with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content(json("token", token, "newPassword", "new-op-pass-1")))
                .andExpect(status().isNoContent());

        me(first).andExpect(status().isUnauthorized());
        me(second).andExpect(status().isUnauthorized());
        assertThat(twoFactorEnabled(op1)).isTrue();
        login(OP1, "new-op-pass-1").andExpect(status().isOk()).andExpect(jsonPath("$.mfaRequired").value(true));
    }

    private byte[] setup(Cookie session) throws Exception {
        ResultActions result = mockMvc.perform(MockMvcRequestBuilders.post("/api/v1/users/me/2fa/setup").with(csrf()).cookie(session))
                .andExpect(status().isOk());
        String secret = read(result, "$.secret");
        return base32(secret);
    }

    private static byte[] base32(String encoded) {
        String alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567";
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        int buffer = 0;
        int bits = 0;
        for (char c : encoded.toCharArray()) {
            buffer = (buffer << 5) | alphabet.indexOf(c);
            bits += 5;
            if (bits >= 8) {
                out.write((buffer >> (bits - 8)) & 0xff);
                bits -= 8;
            }
        }
        return out.toByteArray();
    }
}
