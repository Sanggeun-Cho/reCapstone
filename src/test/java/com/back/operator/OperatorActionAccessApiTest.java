package com.back.operator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.back.operator.api.OperatorDto;
import com.back.support.OperatorActionTestSupport;
import jakarta.servlet.http.Cookie;
import java.util.List;
import java.util.function.Consumer;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpMethod;

/**
 * 운영 변경 작업 공통: 권한, 본인 재확인, 입력 검증, 대상 없음, 운영 기록 실패 (TEST_SPEC 10장 OPS-100~106, 이슈 #44).
 */
class OperatorActionAccessApiTest extends OperatorActionTestSupport {

    private static final long MISSING = 999_999L;

    /** C1~C7 (메서드, 경로) */
    private List<Object[]> endpoints() {
        return List.of(
                new Object[] {HttpMethod.POST, groupRestoreUrl(g)},
                new Object[] {HttpMethod.POST, spaceRestoreUrl(s2)},
                new Object[] {HttpMethod.POST, cancellationUrl(MISSING)},
                new Object[] {HttpMethod.PUT, operatorAssigneeUrl(s)},
                new Object[] {HttpMethod.POST, twoFactorResetUrl(bob)},
                new Object[] {HttpMethod.POST, suspensionUrl(bob)},
                new Object[] {HttpMethod.POST, releaseUrl(bob)});
    }

    private String bodyFor(HttpMethod method) {
        return method == HttpMethod.PUT ? assigneeBody(dave, REASON, "000000") : actionBody(REASON, "000000");
    }

    @Test
    @DisplayName("OPS-100: 비로그인 / bob / alice(OWNER)가 C1~C7을 부르면 401 / 403 ACCESS_DENIED / 403 ACCESS_DENIED, 아무 변경 없음")
    void nonOperatorsAreRejected() throws Exception {
        // 근거: 정책 10.1, 10.6 제1항
        // given
        archiveGroupRow(g, clock.instant());

        for (Object[] endpoint : endpoints()) {
            HttpMethod method = (HttpMethod) endpoint[0];
            String url = (String) endpoint[1];
            // when / then
            call(method, url, ANON, bodyFor(method)).andExpect(status().isUnauthorized());
            call(method, url, BOB, bodyFor(method)).andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));
            call(method, url, ALICE, bodyFor(method)).andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));
        }

        // then
        assertThat(deletedAt("groups", g)).isNotNull();
        assertThat(assigneeOf(s)).isEqualTo(bob);
        assertThat(suspendedAt(bob)).isNull();
        assertThat(operationLogCount()).isZero();
    }

    @Test
    @DisplayName("OPS-101: 2단계 인증이 꺼진 op0이 C1, C6을 부르면 403 OPERATOR_TWO_FACTOR_REQUIRED")
    void operatorWithoutTwoFactorIsRejected() throws Exception {
        // 근거: 정책 10.2 제2항·제3항
        // given
        archiveGroupRow(g, clock.instant());

        // when / then
        post(groupRestoreUrl(g), OP0, actionBody(REASON, "000000")).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("OPERATOR_TWO_FACTOR_REQUIRED"));
        post(suspensionUrl(bob), OP0, actionBody(REASON, "000000")).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("OPERATOR_TWO_FACTOR_REQUIRED"));
        assertThat(deletedAt("groups", g)).isNotNull();
        assertThat(suspendedAt(bob)).isNull();
    }

    @Test
    @DisplayName("OPS-102: C1·C4에 재확인 없음 / 빈 코드 / 틀린 코드면 400 REAUTH_FAILED, 틀린 코드만 실패 횟수 1씩. G·S 그대로, 운영 기록 없음")
    void reauthIsRequired() throws Exception {
        // 근거: 정책 10.2 제5항, 7.2 제4항
        // given
        archiveGroupRow(g, clock.instant());

        // when / then: C1
        post(groupRestoreUrl(g), OP1, actionBody(REASON, null)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("REAUTH_FAILED"));
        post(groupRestoreUrl(g), OP1, actionBody(REASON, "")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("REAUTH_FAILED"));
        assertThat(loginFailures(op1)).isZero();
        post(groupRestoreUrl(g), OP1, actionBody(REASON, wrongCode(op1Secret))).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("REAUTH_FAILED"));
        assertThat(loginFailures(op1)).isEqualTo(1);

        // when / then: C4 (그룹이 보관 중이어도 재확인이 대상 확인보다 먼저다)
        put(operatorAssigneeUrl(s), OP1, assigneeBody(dave, REASON, null)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("REAUTH_FAILED"));
        put(operatorAssigneeUrl(s), OP1, assigneeBody(dave, REASON, "")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("REAUTH_FAILED"));
        assertThat(loginFailures(op1)).isEqualTo(1);
        put(operatorAssigneeUrl(s), OP1, assigneeBody(dave, REASON, wrongCode(op1Secret)))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("REAUTH_FAILED"));
        assertThat(loginFailures(op1)).isEqualTo(2);

        // then
        assertThat(deletedAt("groups", g)).isNotNull();
        assertThat(assigneeOf(s)).isEqualTo(bob);
        assertThat(operationLogCount()).isZero();
    }

    @Test
    @DisplayName("OPS-102a: C6 bob에 틀린 코드 5회 연속이면 1~4회 400 REAUTH_FAILED, 5회째 423 ACCOUNT_LOCKED. bob 정지 안 됨")
    void wrongCodesLockOperator() throws Exception {
        // 근거: 정책 7.2 제4항, 10.2 제5항
        for (int i = 1; i <= 4; i++) {
            // when / then
            post(suspensionUrl(bob), OP1, actionBody(REASON, wrongCode(op1Secret))).andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("REAUTH_FAILED"));
        }
        post(suspensionUrl(bob), OP1, actionBody(REASON, wrongCode(op1Secret))).andExpect(status().isLocked())
                .andExpect(jsonPath("$.code").value("ACCOUNT_LOCKED"));

        // then
        assertThat(suspendedAt(bob)).isNull();
        assertThat(operationLogCount()).isZero();
    }

    @Test
    @DisplayName("OPS-102b: 없는 그룹 id로 C1을 틀린 코드로 부르면 404가 아니라 400 REAUTH_FAILED (재확인 없이 대상 존재를 알 수 없음)")
    void reauthComesBeforeExistence() throws Exception {
        // 근거: 이슈 #44 "검사 순서" (재확인 → 대상 존재)
        // when / then
        post(groupRestoreUrl(MISSING), OP1, actionBody(REASON, wrongCode(op1Secret))).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("REAUTH_FAILED"));
    }

    @Test
    @DisplayName("OPS-103: C1·C4의 사유가 없음·공백·탭뿐·501자면 400 INVALID_INPUT(실패 횟수 0), 500자면 204·200")
    void reasonIsValidated() throws Exception {
        // 근거: 정책 10.6 제1항, OperatorDto.REASON_MAX
        // given
        archiveGroupRow(g, clock.instant());
        String code = "\"reauth\":{\"code\":\"" + wrongCode(op1Secret) + "\"}";
        List<String> invalid = List.of(
                "{" + code + "}",
                "{\"reason\":\"   \"," + code + "}",
                "{\"reason\":\"\\t\\t\"," + code + "}",
                "{\"reason\":\"" + "가".repeat(OperatorDto.REASON_MAX + 1) + "\"," + code + "}");

        // when / then
        for (String body : invalid) {
            post(groupRestoreUrl(g), OP1, body).andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
            put(operatorAssigneeUrl(s), OP1, "{\"userId\":" + dave + "," + body.substring(1))
                    .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_INPUT"));
        }
        assertThat(loginFailures(op1)).isZero();

        // when / then: 500자는 통과 (그룹을 먼저 복구해야 C4가 S를 찾는다)
        String reason500 = "가".repeat(OperatorDto.REASON_MAX);
        post(groupRestoreUrl(g), OP1, actionBody(reason500, nextCode(op1Secret))).andExpect(status().isNoContent());
        put(operatorAssigneeUrl(s), OP1, assigneeBody(dave, reason500, nextCode(op1Secret))).andExpect(status().isOk());
    }

    @Test
    @DisplayName("OPS-104: C1~C7에 없는 id로 올바른 요청을 보내면 모두 404 NOT_FOUND (재확인 통과, 실패 횟수 0)")
    void missingTargets() throws Exception {
        // 근거: 정책 4.3 제5항, 이슈 #44 "검사 순서"
        // when / then
        post(groupRestoreUrl(MISSING), OP1, validBody()).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
        post(spaceRestoreUrl(MISSING), OP1, validBody()).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
        post(cancellationUrl(MISSING), OP1, validBody()).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
        put(operatorAssigneeUrl(MISSING), OP1, validAssigneeBody(dave)).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
        post(twoFactorResetUrl(MISSING), OP1, validBody()).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
        post(suspensionUrl(MISSING), OP1, validBody()).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
        post(releaseUrl(MISSING), OP1, validBody()).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));

        // then
        assertThat(loginFailures(op1)).isZero();
        assertThat(operationLogCount()).isZero();
    }

    @Test
    @DisplayName("OPS-105: bob / op0 / 정지된 op2의 id로 C1~C7 서비스를 직접 부르면 403 ACCESS_DENIED / OPERATOR_TWO_FACTOR_REQUIRED / ACCESS_DENIED")
    void serviceGuardsEveryAction() {
        // 근거: 정책 10.2 제3항, 10.7 제7항 (서비스 계층 판정 OperatorGuard)
        // given
        archiveGroupRow(g, clock.instant());
        suspendRow(op2);
        OperatorDto.ActionReq req = new OperatorDto.ActionReq(REASON, new OperatorDto.ReauthCode("000000"));
        OperatorDto.AssigneeReq assigneeReq =
                new OperatorDto.AssigneeReq(dave, REASON, new OperatorDto.ReauthCode("000000"));
        List<Consumer<Long>> actions = List.of(
                id -> actionService.restoreGroup(id, g, req),
                id -> actionService.restoreSpace(id, s2, req),
                id -> actionService.cancelHandover(id, MISSING, req),
                id -> actionService.changeAssignee(id, s, assigneeReq),
                id -> actionService.resetTwoFactor(id, carol, req),
                id -> actionService.suspend(id, carol, req),
                id -> actionService.unsuspend(id, carol, req));

        for (Consumer<Long> action : actions) {
            // when / then
            assertThat(errorCode(catchThrowable(() -> as(bob, () -> { action.accept(bob); return null; }))))
                    .isEqualTo("ACCESS_DENIED");
            assertThat(errorCode(catchThrowable(() -> as(op0, () -> { action.accept(op0); return null; }))))
                    .isEqualTo("OPERATOR_TWO_FACTOR_REQUIRED");
            assertThat(errorCode(catchThrowable(() -> as(op2, () -> { action.accept(op2); return null; }))))
                    .isEqualTo("ACCESS_DENIED");
        }

        // then
        assertThat(deletedAt("groups", g)).isNotNull();
        assertThat(assigneeOf(s)).isEqualTo(bob);
        assertThat(suspendedAt(carol)).isNull();
        assertThat(operationLogCount()).isZero();
    }

    @Test
    @DisplayName("OPS-106: 운영 기록 INSERT가 실패하면 C1·C5·C6 모두 롤백된다. 알림 0, 메일 0, bob 세션 유지")
    void failedOperationLogRollsBackEverything() throws Exception {
        // 근거: 정책 10.4 제1항 (업무 변경과 운영 기록은 함께 커밋되거나 함께 롤백된다)
        // given
        archiveGroupRow(g, clock.instant());
        Cookie bobSession = loginCookie(BOB);
        byte[] bobSecret = com.back.auth.support.Totp.newSecret();
        turnOnTwoFactor(bob, bobSecret, com.back.auth.support.RecoveryCodes.generate());
        // 일회용 코드는 구간마다 하나라 세 번 연달아 쓸 수 없으므로 복구 코드로 재확인한다
        OperatorDto.ActionReq c1 = recoveryReq(0);
        OperatorDto.ActionReq c5 = recoveryReq(1);
        OperatorDto.ActionReq c6 = recoveryReq(2);

        // when
        withFailingInsert("operation_log", () -> {
            assertThatThrownBy(() -> as(op1, () -> { actionService.restoreGroup(op1, g, c1); return null; }))
                    .isInstanceOf(DataAccessException.class);
            assertThatThrownBy(() -> as(op1, () -> { actionService.resetTwoFactor(op1, bob, c5); return null; }))
                    .isInstanceOf(DataAccessException.class);
            assertThatThrownBy(() -> as(op1, () -> { actionService.suspend(op1, bob, c6); return null; }))
                    .isInstanceOf(DataAccessException.class);
        });

        // then
        assertThat(deletedAt("groups", g)).isNotNull();
        assertThat(twoFactorEnabled(bob)).isTrue();
        assertThat(suspendedAt(bob)).isNull();
        assertThat(allNotificationRows()).isZero();
        assertThat(greenMail.getReceivedMessages()).isEmpty();
        assertThat(alive(bobSession)).isTrue();
    }
}
