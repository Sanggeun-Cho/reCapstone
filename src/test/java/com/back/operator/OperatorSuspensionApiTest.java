package com.back.operator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.back.auth.support.RecoveryCodes;
import com.back.auth.support.Totp;
import com.back.common.error.ErrorCode;
import com.back.operator.api.OperatorDto;
import com.back.operator.application.OperatorService;
import com.back.support.OperatorActionTestSupport;
import com.back.support.QueryCounter;
import com.back.user.api.UserDto;
import com.back.user.application.UserService;
import jakarta.servlet.http.Cookie;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.web.servlet.ResultActions;

/**
 * 회원 정지·해제 (TEST_SPEC 10장 OPS-150~165, 정책 10.8, 7.2 제5항, 11.1 제4항, 11.3 제5항, 이슈 #44).
 */
class OperatorSuspensionApiTest extends OperatorActionTestSupport {

    @Autowired
    OperatorService operatorService;

    @Autowired
    UserService userService;

    @Autowired
    QueryCounter queryCounter;

    private ResultActions addOperatorAs(Cookie session, byte[] secret) throws Exception {
        String body = "{\"email\":\"new@ex.com\",\"name\":\"새 운영자\",\"reason\":\"야간 담당 추가\","
                + "\"reauth\":" + json("code", nextCode(secret)) + "}";
        return mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                .post("/api/v1/operator/operators")
                .with(org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf())
                .cookie(session).contentType(org.springframework.http.MediaType.APPLICATION_JSON).content(body));
    }

    @Test
    @DisplayName("OPS-150: 세션 2개인 bob을 정지하면 204. suspended_at = 지금, status ACTIVE, 멤버·담당자 그대로, 두 세션 401, 운영 기록, alice에게 ASSIGNEE_SUSPENDED(S, bob 이름 없음), bob 알림 없음")
    void suspendUser() throws Exception {
        // 근거: 정책 10.8 제1항~제4항, 이슈 #44 "정지 알림"
        // given
        Cookie first = loginCookie(BOB);
        Cookie second = loginCookie(BOB);

        // when
        suspend(bob).andExpect(status().isNoContent());

        // then
        assertThat(suspendedAt(bob)).isEqualTo(clock.instant());
        assertThat(userStatus(bob)).isEqualTo("ACTIVE");
        assertThat(isMember(g, bob)).isTrue();
        assertThat(assigneeOf(s)).isEqualTo(bob);
        me(first).andExpect(status().isUnauthorized());
        me(second).andExpect(status().isUnauthorized());
        assertOperationLog("USER_SUSPENDED", "USER", bob, REASON, op1);
        Map<String, Object> notice = only(ALICE, "ASSIGNEE_SUSPENDED");
        assertTarget(notice, "SPACE", s);
        assertThat(message(notice)).doesNotContain("밥").doesNotContain("운영자1");
        assertThat(notificationRows(bob)).isZero();
    }

    @Test
    @DisplayName("OPS-151: 정지된 bob이 올바른 비밀번호로 로그인하면 403 ACCOUNT_SUSPENDED(실패 횟수 그대로), 틀린 비밀번호면 401 INVALID_CREDENTIALS")
    void suspendedLogin() throws Exception {
        // 근거: 정책 7.2 제5항, 7.2 제2항 (비밀번호를 모르면 정지 사실이 드러나지 않음)
        // given
        suspendOk(bob);

        // when / then
        login(BOB, PASSWORD).andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("ACCOUNT_SUSPENDED"));
        assertThat(loginFailures(bob)).isZero();
        login(BOB, "wrong-password-1").andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"));
    }

    @Test
    @DisplayName("OPS-152: 2단계 인증을 켠 정지 bob은 비밀번호 단계에서 403 ACCOUNT_SUSPENDED (mfaRequired 응답 없음)")
    void suspendedLoginWithTwoFactor() throws Exception {
        // 근거: 정책 7.2 제5항
        // given
        turnOnTwoFactor(bob, Totp.newSecret(), RecoveryCodes.generate());
        suspendOk(bob);

        // when / then
        login(BOB, PASSWORD).andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("ACCOUNT_SUSPENDED"))
                .andExpect(jsonPath("$.mfaRequired").doesNotExist());
    }

    @Test
    @DisplayName("OPS-152a: 로그인 1단계만 마친 bob 세션은 정지 뒤 틀린 코드 / 올바른 코드 / 복구 코드 모두 403 ACCOUNT_SUSPENDED. 실패 횟수 그대로, 복구 코드 소모 없음")
    void pendingMfaSessionIsBlockedAfterSuspension() throws Exception {
        // 근거: 이슈 #44 "2단계 로그인 중인 세션" (코드 확인 전에 정지 검사)
        // given
        byte[] secret = Totp.newSecret();
        List<String> recovery = RecoveryCodes.generate();
        turnOnTwoFactor(bob, secret, recovery);
        Cookie partial = partialSession(BOB);
        suspendOk(bob);

        // when / then
        loginMfa(partial, wrongCode(secret)).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCOUNT_SUSPENDED"));
        loginMfa(partial, currentCode(secret)).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCOUNT_SUSPENDED"));
        loginMfa(partial, recovery.getFirst()).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCOUNT_SUSPENDED"));
        assertThat(loginFailures(bob)).isZero();
        assertThat(liveRecoveryCodes(bob)).isEqualTo(recovery.size());
        assertThat(count("SELECT count(*) FROM recovery_code WHERE user_id = ? AND used_at IS NOT NULL", bob)).isZero();
    }

    @Test
    @DisplayName("OPS-152b: 정지된 bob이 틀린 비밀번호 5회로 잠기면 올바른 비밀번호에도 423 ACCOUNT_LOCKED (잠금이 먼저)")
    void lockComesBeforeSuspension() throws Exception {
        // 근거: 정책 7.2 제4항·제5항
        // given
        suspendRow(bob);
        for (int i = 0; i < 5; i++) {
            login(BOB, "wrong-password-1");
        }

        // when / then
        login(BOB, PASSWORD).andExpect(status().isLocked()).andExpect(jsonPath("$.code").value("ACCOUNT_LOCKED"));
    }

    @Test
    @DisplayName("OPS-153: 정지를 해제하면 204, bob은 로그인해 S 파일 목록을 본다. suspended_at NULL, 운영 기록 USER_UNSUSPENDED, 해제 알림 없음")
    void releaseSuspension() throws Exception {
        // 근거: 정책 10.8 제1항·제3항
        // given
        suspendOk(bob);
        clearNotifications();

        // when
        release(bob).andExpect(status().isNoContent());

        // then
        assertThat(suspendedAt(bob)).isNull();
        Cookie session = loginCookie(BOB);
        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                .get("/api/v1/spaces/" + s + "/items").cookie(session)).andExpect(status().isOk());
        assertOperationLog("USER_UNSUSPENDED", "USER", bob, REASON, op1);
        assertThat(allNotificationRows()).isZero();
    }

    @Test
    @DisplayName("OPS-154: 정지 상태 충돌 — 이미 정지 / 정지 아님 해제 / 인증 대기 정지·해제 / 탈퇴자 / 자기 해제")
    void suspensionStateConflicts() throws Exception {
        // 근거: 정책 10.8 제1항, 이슈 #44 "409 검사 순서" C6·C7
        // given
        suspendOk(bob);
        long pending = createPendingUser("pending@example.com");
        withdraw(MALLORY).andExpect(status().is2xxSuccessful());

        // when / then
        suspend(bob).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("ALREADY_SUSPENDED"));
        release(carol).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("NOT_SUSPENDED"));
        suspend(pending).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("ACCOUNT_NOT_ACTIVE"));
        release(pending).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("NOT_SUSPENDED"));
        suspend(mallory).andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("NOT_FOUND"));
        release(mallory).andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("NOT_FOUND"));
        release(op1).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("NOT_SUSPENDED"));
        assertThat(operationLogCount()).isEqualTo(1);
    }

    @Test
    @DisplayName("OPS-155: op1이 자기 계정을 정지하면 409 OPERATOR_SELF_TARGET")
    void cannotSuspendSelf() throws Exception {
        // 근거: 정책 10.7 제7항
        // when / then
        suspend(op1).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("OPERATOR_SELF_TARGET"));
        assertThat(suspendedAt(op1)).isNull();
    }

    @Test
    @DisplayName("OPS-156: 다른 운영자 op2를 정지하면 204, op2 세션 401, 로그인 403 ACCOUNT_SUSPENDED, 운영자 추가 직접 호출 403 ACCESS_DENIED")
    void suspendAnotherOperator() throws Exception {
        // 근거: 정책 10.8 제7항, 이슈 #44 "운영자 해제"
        // given
        Cookie first = mfaSession(OP2, op2Secret);
        Cookie second = mfaSession(OP2, op2Secret);

        // when
        suspend(op2).andExpect(status().isNoContent());

        // then
        me(first).andExpect(status().isUnauthorized());
        me(second).andExpect(status().isUnauthorized());
        login(OP2, PASSWORD).andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("ACCOUNT_SUSPENDED"));
        OperatorDto.AddReq add = new OperatorDto.AddReq("new@ex.com", "새 운영자", "야간 담당 추가",
                new OperatorDto.ReauthCode(nextCode(op2Secret)));
        assertThat(errorCode(catchThrowable(() -> as(op2, () -> operatorService.add(op2, add)))))
                .isEqualTo("ACCESS_DENIED");
    }

    @Test
    @DisplayName("OPS-156a: 정지를 해제한 op2는 다시 로그인·2단계 인증을 거쳐 운영자 API를 쓴다 (204 / 200 / 201)")
    void releasedOperatorWorksAgain() throws Exception {
        // 근거: 정책 10.8 제3항
        // given
        suspend(op2).andExpect(status().isNoContent());

        // when
        release(op2).andExpect(status().isNoContent());

        // then
        Cookie session = mfaSession(OP2, op2Secret);
        addOperatorAs(session, op2Secret).andExpect(status().isCreated());
    }

    @Test
    @DisplayName("OPS-157: bob이 여러 스페이스 담당이면 활성 그룹의 다른 OWNER에게만 알린다(G의 S → alice, G2의 S5 → carol). 본인 OWNER·보관 그룹·삭제 스페이스는 없음")
    void suspensionNoticeTargets() throws Exception {
        // 근거: 정책 10.8 제4항, 이슈 #44 "정지 알림"
        // given
        long g2 = createGroup(carol, "G2");
        join(g2, carol, bob);
        long s5 = createSpace(carol, g2, "S5");
        assign(carol, s5, bob);
        long g3 = createGroup(bob, "G3");
        long s6 = createSpace(bob, g3, "S6");
        assign(bob, s6, bob);
        long g4 = createGroup(dave, "G4");
        join(g4, dave, bob);
        long s7 = createSpace(dave, g4, "S7");
        assign(dave, s7, bob);
        archiveGroupRow(g4, clock.instant());
        long s8 = createSpace(alice, g, "S8");
        assign(alice, s8, bob);
        archiveSpaceRow(s8, clock.instant());
        clearNotifications();

        // when
        suspend(bob).andExpect(status().isNoContent());

        // then
        assertTarget(only(ALICE, "ASSIGNEE_SUSPENDED"), "SPACE", s);
        assertTarget(only(CAROL, "ASSIGNEE_SUSPENDED"), "SPACE", s5);
        assertThat(notificationRows(bob)).isZero();
        assertThat(notificationRows(dave)).isZero();
        assertThat(allNotificationRows()).isEqualTo(2);
    }

    @Test
    @DisplayName("OPS-157: 정지 알림 대상 조회의 SQL 수는 담당 스페이스 수와 관계없다 (담당 1개인 dave와, 알림 대상이 아닌 담당 4개를 더 가진 bob이 같음)")
    void suspensionNoticeQueryCount() throws Exception {
        // 근거: 이슈 #44 "정지 알림"(JPA 프로젝션 쿼리 하나), NFR-04
        // given: dave는 S2 담당 1개. bob은 S 외에 본인 OWNER 그룹 2개, 보관 그룹 1개, 삭제 스페이스 1개를 더 담당(알림은 둘 다 alice 1건)
        assign(alice, s2, dave);
        long g3 = createGroup(bob, "G3");
        assign(bob, createSpace(bob, g3, "S6"), bob);
        assign(bob, createSpace(bob, g3, "S6b"), bob);
        long g4 = createGroup(carol, "G4");
        join(g4, carol, bob);
        long s7 = createSpace(carol, g4, "S7");
        assign(carol, s7, bob);
        archiveGroupRow(g4, clock.instant());
        long s8 = createSpace(alice, g, "S8");
        assign(alice, s8, bob);
        archiveSpaceRow(s8, clock.instant());
        OperatorDto.ActionReq forDave = recoveryReq(0);
        OperatorDto.ActionReq forBob = recoveryReq(1);

        // when
        queryCounter.reset();
        as(op1, () -> { actionService.suspend(op1, dave, forDave); return null; });
        int one = queryCounter.count();
        queryCounter.reset();
        as(op1, () -> { actionService.suspend(op1, bob, forBob); return null; });
        int five = queryCounter.count();

        // then
        assertThat(notificationRows(alice, "ASSIGNEE_SUSPENDED")).isEqualTo(2);
        assertThat(five).isEqualTo(one);
    }

    @Test
    @DisplayName("OPS-158: 인수자 carol이 정지돼도 H는 RECEIVER_TURN 그대로다. 만료 임박 알림은 쌓이되 메일 할 일은 없고, 기한이 지나면 EXPIRED로 취소된다")
    void suspensionDoesNotChangeHandover() throws Exception {
        // 근거: 정책 10.8 제5항·제6항, 11.3 제5항
        // given
        long h = startByBob();
        signOk(BOB, h);
        suspendOk(carol);
        clearNotifications();

        // when / then: 정지가 인계를 바꾸지 않음
        assertThat(stateOf(h)).isEqualTo("RECEIVER_TURN");
        moveTo(expiresAt(h).minus(Duration.ofHours(23)));
        reminderJob.run();
        assertThat(notificationRows(carol, "HANDOVER_EXPIRING")).isEqualTo(1);
        assertThat(mailJobs(carol)).isZero();
        moveTo(expiresAt(h));
        expiryJob.run();

        // then
        assertThat(stateOf(h)).isEqualTo("CANCELED");
        assertThat(column(h, "cancel_reason")).isEqualTo("EXPIRED");
        assertThat(notificationRows(carol, "HANDOVER_CANCELLED")).isEqualTo(1);
        assertThat(mailJobs(carol)).isZero();
    }

    @Test
    @DisplayName("OPS-159: 정지된 carol에게 서명 차례가 오면 앱 안 알림 1개, notification_mail 행 없음")
    void suspendedSignerGetsNoMailJob() throws Exception {
        // 근거: 정책 10.8 제6항, 11.3 제5항
        // given
        long h = startByBob();
        suspendRow(carol);
        clearNotifications();

        // when
        signOk(BOB, h);

        // then
        assertThat(notificationRows(carol, "SIGNATURE_TURN")).isEqualTo(1);
        assertThat(mailJobs(carol)).isZero();
    }

    @Test
    @DisplayName("OPS-160: carol의 서명 차례 메일 할 일이 대기 중일 때 carol이 정지되면 메일 처리기는 보내지 않는다(발송 직전 확인)")
    void pendingMailIsDroppedAfterSuspension() throws Exception {
        // 근거: 정책 11.3 제5항, 이슈 #44 NotificationRecipients.canMail
        // given
        long h = startByBob();
        signOk(BOB, h);
        assertThat(mailJobs(carol)).isEqualTo(1);
        greenMail.purgeEmailFromAllMailboxes();
        suspendRow(carol);

        // when
        drainMail();

        // then
        assertThat(mailsTo(CAROL)).isEmpty();
    }

    @Test
    @DisplayName("OPS-161: 정지된 bob의 비밀번호 재설정 요청은 같은 응답(202), 재설정 204, 로그인은 403 ACCOUNT_SUSPENDED")
    void passwordResetDoesNotLiftSuspension() throws Exception {
        // 근거: 정책 7.6 제3항, 10.8 제2항, 이슈 #44 "정지 계정의 비밀번호 재설정"
        // given
        suspendOk(bob);
        greenMail.purgeEmailFromAllMailboxes();

        // when
        post("/api/v1/auth/password-reset", ANON, json("email", BOB)).andExpect(status().isAccepted());
        String token = lastMailToken(BOB);
        post("/api/v1/auth/password-reset/confirm", ANON, json("token", token, "newPassword", "new-horse-battery-1"))
                .andExpect(status().isNoContent());

        // then
        login(BOB, "new-horse-battery-1").andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCOUNT_SUSPENDED"));
        assertThat(suspendedAt(bob)).isNotNull();
    }

    @Test
    @DisplayName("OPS-162: 정지된 bob에 대한 그룹 작업(G2 초대 201, S 긴급 재지정 bob → carol 200)은 그대로 된다")
    void groupActionsOnSuspendedUser() throws Exception {
        // 근거: 정책 10.8 제3항, 이슈 #44 확인 필요 9
        // given
        long g2 = createGroup(alice, "G2");
        suspendOk(bob);

        // when / then
        post("/api/v1/groups/" + g2 + "/invitations", ALICE, body("\"email\":\"" + BOB + "\""))
                .andExpect(status().isCreated());
        post("/api/v1/spaces/" + s + "/forced-reassignment", ALICE,
                body("\"userId\":" + carol + ",\"reason\":\"연락 두절\"")).andExpect(status().isOk());
        assertThat(assigneeOf(s)).isEqualTo(carol);
    }

    @Test
    @DisplayName("OPS-163: 정지된 bob 이메일로 인증 메일 재발송·가입·운영자 추가를 해도 정지가 인증 대기로 오인되지 않는다")
    void suspensionIsNotPending() throws Exception {
        // 근거: 이슈 #44 "정지 저장" (status에 값을 더하지 않음)
        // given
        suspendOk(bob);
        greenMail.purgeEmailFromAllMailboxes();

        // when / then
        post("/api/v1/auth/email-verification/resend", ANON, json("email", BOB)).andExpect(status().is2xxSuccessful());
        assertThat(mailsTo(BOB)).isEmpty();
        signup(BOB, "another-horse-1").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("EMAIL_DUPLICATED"));
        post("/api/v1/operator/operators", OP1, "{\"email\":\"" + BOB + "\",\"name\":\"밥\",\"reason\":\"추가\","
                + "\"reauth\":" + json("code", nextCode(op1Secret)) + "}")
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("OPERATOR_EMAIL_IN_USE"));

        // then
        assertThat(userStatus(bob)).isEqualTo("ACTIVE");
        assertThat(suspendedAt(bob)).isNotNull();
    }

    @Test
    @DisplayName("OPS-164: status = PENDING인 계정에 suspended_at을 넣으면 DB CHECK 위반")
    void pendingAccountCannotBeSuspendedInDb() {
        // 근거: 이슈 #44 마이그레이션 ck_users_suspended_active
        // given
        long pending = createPendingUser("pending@example.com");

        // when
        Throwable thrown = catchThrowable(() -> suspendRow(pending));

        // then
        assertThat(thrown).isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("ck_users_suspended_active");
    }

    @Test
    @DisplayName("OPS-165: 정지와 해제가 동시에 오면 최종 상태와 운영 기록이 일치한다, 500 없음")
    void concurrentSuspendAndRelease() throws Exception {
        // 근거: 이슈 #44 "잠금 순서" (users 행 FOR UPDATE)
        // given
        OperatorDto.ActionReq suspendReq = validReq();
        OperatorDto.ActionReq releaseReq = recoveryReq(0);

        // when
        race(() -> as(op1, () -> { actionService.suspend(op1, bob, suspendReq); return "s"; }),
                () -> as(op1, () -> { actionService.unsuspend(op1, bob, releaseReq); return "u"; }));

        // then
        long suspended = operationLogCount("USER_SUSPENDED");
        long released = operationLogCount("USER_UNSUSPENDED");
        assertThat(suspended).isEqualTo(1);
        assertThat(suspendedAt(bob) != null).isEqualTo(released == 0);
    }

    @Test
    @DisplayName("OPS-165: 정지 두 번이 동시에 오면 하나는 204, 하나는 409 ALREADY_SUSPENDED, 운영 기록 1행")
    void concurrentSuspends() throws Exception {
        // 근거: 이슈 #44 "잠금 순서"
        // given
        OperatorDto.ActionReq first = validReq();
        OperatorDto.ActionReq second = recoveryReq(0);

        // when
        List<Outcome> outcomes = race(
                () -> as(op1, () -> { actionService.suspend(op1, bob, first); return "ok"; }),
                () -> as(op1, () -> { actionService.suspend(op1, bob, second); return "ok"; }));

        // then
        assertThat(outcomes).filteredOn(Outcome::succeeded).hasSize(1);
        assertThat(outcomes).filteredOn(o -> !o.succeeded()).extracting(Outcome::error)
                .containsExactly(ErrorCode.valueOf("ALREADY_SUSPENDED"));
        assertThat(operationLogCount("USER_SUSPENDED")).isEqualTo(1);
    }

    @Test
    @DisplayName("OPS-165: 정지와 dave의 탈퇴가 동시에 오면 하나는 성공하고 다른 쪽은 404거나 탈퇴 성공이다, 500 없음")
    void suspendRacingWithdrawal() throws Exception {
        // 근거: 이슈 #44 "잠금 순서" (회원 대상 작업은 users 행을 삭제 여부와 관계없이 FOR UPDATE)
        // given
        OperatorDto.ActionReq req = validReq();

        // when
        List<Outcome> outcomes = race(
                () -> as(op1, () -> { actionService.suspend(op1, dave, req); return "suspended"; }),
                () -> as(dave, () -> { userService.withdraw(dave, PASSWORD, null); return "withdrawn"; }));

        // then
        assertThat(outcomes.get(1).succeeded()).as("탈퇴는 어느 순서든 성공").isTrue();
        if (!outcomes.get(0).succeeded()) {
            assertThat(outcomes.get(0).error()).isEqualTo(ErrorCode.NOT_FOUND);
            assertThat(operationLogCount("USER_SUSPENDED")).isZero();
        } else {
            assertThat(operationLogCount("USER_SUSPENDED")).isEqualTo(1);
        }
    }

    @Test
    @DisplayName("OPS-165a: bob의 프로필 수정이 정지 전에 읽고 정지 뒤에 커밋해도 정지가 풀리지 않는다")
    void profileUpdateDoesNotUndoSuspension() throws Exception {
        // 근거: 정책 10.8 제1항·제2항. Gemini PR 리뷰(users 행 갱신 유실)
        // given
        OperatorDto.ActionReq req = validReq();
        CountDownLatch read = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        CompletableFuture<Void> update = CompletableFuture.runAsync(
                () -> transactionTemplate.executeWithoutResult(tx -> {
                    userService.updateMe(bob, new UserDto.UpdateReq("밥", null));
                    read.countDown();
                    try {
                        release.await(10, TimeUnit.SECONDS);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                }));
        assertThat(read.await(10, TimeUnit.SECONDS)).as("수정이 커밋 전에 멈춤").isTrue();

        // when
        as(op1, () -> { actionService.suspend(op1, bob, req); return null; });
        release.countDown();
        update.get(10, TimeUnit.SECONDS);

        // then
        assertThat(suspendedAt(bob)).isNotNull();
        assertThat(jdbcTemplate.queryForObject("SELECT name FROM users WHERE id = ?", String.class, bob)).isEqualTo("밥");
    }
}
