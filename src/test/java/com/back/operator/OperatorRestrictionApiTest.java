package com.back.operator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.back.auth.application.TwoFactorService;
import com.back.auth.support.RecoveryCodes;
import com.back.auth.support.Totp;
import com.back.support.OperatorTestSupport;
import com.back.user.application.UserService;
import com.jayway.jsonpath.JsonPath;
import jakarta.servlet.http.Cookie;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

/**
 * 운영자가 쓸 수 없는 기능 (TEST_SPEC OPS-30~37, 정책 10.2 제3항).
 */
class OperatorRestrictionApiTest extends OperatorTestSupport {

    @Autowired
    UserService userService;

    @Autowired
    TwoFactorService twoFactorService;

    @Test
    @DisplayName("OPS-30: 운영자는 그룹을 만들 수 없다(끝 슬래시 경로 포함)")
    void cannotCreateGroup() throws Exception {
        long before = count("SELECT count(*) FROM groups");

        for (String url : List.of("/api/v1/groups", "/api/v1/groups/")) {
            post(url, OP1, json("name", "운영그룹"))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("OPERATOR_NOT_ALLOWED"));
        }
        assertThat(count("SELECT count(*) FROM groups")).isEqualTo(before);
    }

    @Test
    @DisplayName("OPS-31: 운영자 이메일로 초대할 수는 있지만 운영자는 초대를 보거나 수락·거절할 수 없다")
    void cannotUseInvitation() throws Exception {
        String created = body(post("/api/v1/groups/" + g + "/invitations", ALICE, json("email", OP1))
                .andExpect(status().isCreated()));
        long invitationId = ((Number) JsonPath.read(created, "$.id")).longValue();

        for (MockHttpServletRequestBuilder request : List.of(
                MockMvcRequestBuilders.get("/api/v1/users/me/invitations"),
                MockMvcRequestBuilders.post("/api/v1/invitations/" + invitationId + "/accept"),
                MockMvcRequestBuilders.post("/api/v1/invitations/" + invitationId + "/decline"))) {
            mockMvc.perform(request.with(csrf()).cookie(session(OP1)))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("OPERATOR_NOT_ALLOWED"));
        }
        assertThat(count("SELECT count(*) FROM group_member WHERE user_id = ?", op1)).isZero();
        assertThat(jdbcTemplate.queryForObject("SELECT status FROM invitation WHERE id = ?", String.class, invitationId))
                .isEqualTo("PENDING");
    }

    @Test
    @DisplayName("OPS-32: 그룹·스페이스·파일·챗봇·인계 API는 멤버 여부 판정 전에 OPERATOR_NOT_ALLOWED로 막힌다")
    void cannotUseGroupFeatures() throws Exception {
        List<MockHttpServletRequestBuilder> requests = List.of(
                MockMvcRequestBuilders.get("/api/v1/groups/" + g),
                MockMvcRequestBuilders.get("/api/v1/spaces/" + s),
                MockMvcRequestBuilders.get("/api/v1/spaces/" + s + "/items"),
                MockMvcRequestBuilders.post("/api/v1/spaces/" + s + "/chat/messages")
                        .contentType(MediaType.APPLICATION_JSON).content(json("question", "질문")),
                MockMvcRequestBuilders.get("/api/v1/spaces/" + s + "/handovers"));

        for (MockHttpServletRequestBuilder request : requests) {
            mockMvc.perform(request.with(csrf()).cookie(session(OP1)))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("OPERATOR_NOT_ALLOWED"));
        }
    }

    @Test
    @DisplayName("OPS-33: 운영자는 올바른 재확인 값이어도 탈퇴하거나 2단계 인증을 끌 수 없고 세션은 유지된다")
    void cannotWithdrawOrDisableTwoFactor() throws Exception {
        Cookie session = session(OP1);

        mockMvc.perform(MockMvcRequestBuilders.post("/api/v1/users/me/withdrawal").with(csrf()).cookie(session)
                        .contentType(MediaType.APPLICATION_JSON).content(json("code", nextCode(op1Secret))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("OPERATOR_NOT_ALLOWED"));
        mockMvc.perform(MockMvcRequestBuilders.post("/api/v1/users/me/2fa/disable").with(csrf()).cookie(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json("password", PASSWORD, "code", nextCode(op1Secret))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("OPERATOR_NOT_ALLOWED"));

        assertThat(userIdByEmail(OP1)).isEqualTo(op1);
        assertThat(jdbcTemplate.queryForObject("SELECT status FROM users WHERE id = ?", String.class, op1))
                .isEqualTo("ACTIVE");
        assertThat(twoFactorEnabled(op1)).isTrue();
        me(session).andExpect(status().isOk());
    }

    @Test
    @DisplayName("OPS-34: 운영자도 내 정보, 비밀번호 변경, 세션 관리, 복구 코드 재발급은 쓸 수 있다")
    void allowedAccountFeatures() throws Exception {
        Cookie session = session(OP1);
        mfaSession(OP1, op1Secret);
        mfaSession(OP1, op1Secret);

        me(session).andExpect(status().isOk()).andExpect(jsonPath("$.role").value("OPERATOR"));
        mockMvc.perform(MockMvcRequestBuilders.put("/api/v1/users/me").with(csrf()).cookie(session)
                        .contentType(MediaType.APPLICATION_JSON).content(json("name", "운영자일")))
                .andExpect(status().isOk());

        String sessions = body(mockMvc.perform(MockMvcRequestBuilders.get("/api/v1/auth/sessions").cookie(session))
                .andExpect(status().isOk()));
        List<String> others = JsonPath.read(sessions, "$[?(@.current == false)].id");
        assertThat(others).hasSize(2);
        mockMvc.perform(MockMvcRequestBuilders.delete("/api/v1/auth/sessions/{id}", others.getFirst()).with(csrf()).cookie(session))
                .andExpect(status().isNoContent());
        mockMvc.perform(MockMvcRequestBuilders.delete("/api/v1/auth/sessions").with(csrf()).cookie(session))
                .andExpect(status().isNoContent());
        mockMvc.perform(MockMvcRequestBuilders.post("/api/v1/users/me/2fa/recovery-codes").with(csrf()).cookie(session)
                        .contentType(MediaType.APPLICATION_JSON).content(json("code", nextCode(op1Secret))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.recoveryCodes.length()").value(RecoveryCodes.COUNT));
        // 비밀번호 변경은 다른 세션을 끊으므로 세션 관리를 확인한 뒤 마지막에 부른다
        mockMvc.perform(MockMvcRequestBuilders.put("/api/v1/users/me/password").with(csrf()).cookie(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json("currentPassword", PASSWORD, "newPassword", "another-pass-9")))
                .andExpect(status().isNoContent());
    }

    @Test
    @DisplayName("OPS-35: 비로그인은 401, 이용자는 2단계 인증을 켜고 로그인해도 운영자 API에서 ACCESS_DENIED다")
    void nonOperatorsDenied() throws Exception {
        mockMvc.perform(MockMvcRequestBuilders.post(OPERATORS).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content(validAddBody()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));

        addOperator(session(BOB), validAddBody())
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));

        byte[] bobSecret = Totp.newSecret();
        turnOnTwoFactor(bob, bobSecret, RecoveryCodes.generate());
        addOperator(mfaSession(BOB, bobSecret), addBody(NEW_OP, "새 운영자", "야간 담당 추가", nextCode(bobSecret)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));

        assertThat(userIdByEmail(NEW_OP)).isNull();
    }

    @Test
    @DisplayName("OPS-36: 운영자의 이메일로 가입하면 이용자 가입과 같은 EMAIL_DUPLICATED다")
    void signupWithOperatorEmail() throws Exception {
        String operator = body(signup(OP1, "signup-pass-1")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("EMAIL_DUPLICATED")));
        String user = body(signup(BOB, "signup-pass-1").andExpect(status().isConflict()));

        assertThat(JsonPath.<String>read(operator, "$.detail")).isEqualTo(JsonPath.<String>read(user, "$.detail"));
    }

    @Test
    @DisplayName("OPS-37: 서비스를 직접 불러도 운영자의 탈퇴·2단계 인증 끄기는 재확인 전에 OPERATOR_NOT_ALLOWED다")
    void serviceLayerBlocks() {
        // 틀린 재확인 값이어도 REAUTH_FAILED가 아니라 OPERATOR_NOT_ALLOWED이고 실패 횟수가 늘지 않는다(재확인보다 먼저 거부)
        assertThat(errorCode(catchThrowable(() -> userService.withdraw(op1, "wrong-password", wrongCode(op1Secret)))))
                .isEqualTo("OPERATOR_NOT_ALLOWED");
        assertThat(errorCode(catchThrowable(() -> twoFactorService.disable(op1, "wrong-password", wrongCode(op1Secret)))))
                .isEqualTo("OPERATOR_NOT_ALLOWED");
        assertThat(loginFailures(op1)).isZero();

        Throwable withdraw = catchThrowable(() -> userService.withdraw(op1, null, nextCode(op1Secret)));
        Throwable disable = catchThrowable(() -> twoFactorService.disable(op1, PASSWORD, nextCode(op1Secret)));

        assertThat(errorCode(withdraw)).isEqualTo("OPERATOR_NOT_ALLOWED");
        assertThat(errorCode(disable)).isEqualTo("OPERATOR_NOT_ALLOWED");
        assertThat(userIdByEmail(OP1)).isEqualTo(op1);
        assertThat(twoFactorEnabled(op1)).isTrue();
        assertThat(loginFailures(op1)).isZero();
    }
}
