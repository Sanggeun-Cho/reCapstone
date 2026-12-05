package com.back.handover;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.back.common.error.ErrorCode;
import com.back.support.HandoverTestSupport;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.ResultActions;

/** 인계 기한과 만료 처리 (정책 5.5). 기한 14일, 시작 시각을 T라 한다. */
class HandoverExpiryTest extends HandoverTestSupport {

    private static final int ROUNDS = 3;

    /** bob이 담당자인 새 스페이스에서 문서를 갖추고 인계를 시작한다. 인계 id */
    private long startInNewSpace(String name, String receiverEmail) throws Exception {
        long space = createSpace(alice, g, name);
        assign(alice, space, bob);
        readyDocument(BOB, space);
        return startOk(BOB, space, receiverEmail);
    }

    private void assertExpiredRow(long id, Instant expiresAt) {
        assertThat(stateOf(id)).isEqualTo("CANCELED");
        assertThat(column(id, "cancel_reason")).isEqualTo("EXPIRED");
        assertThat(longColumn(id, "canceled_by")).isNull();
        assertThat(instantColumn(id, "ended_at")).isEqualTo(expiresAt);
        assertThat(longColumn(id, "ongoing_receiver_id")).isNull();
    }

    private ResultActions withdraw(String email) throws Exception {
        return post("/api/v1/users/me/withdrawal", email, body("\"password\":\"" + PASSWORD + "\""));
    }

    @Test
    @DisplayName("EXP-01: 시계가 T+14일−1초이면 bob의 서명은 성공한다")
    void signJustBeforeExpiry() throws Exception {
        long id = startByBob();
        clock.advance(EXPIRY.minusSeconds(1));

        signOk(BOB, id);

        assertThat(stateOf(id)).isEqualTo("RECEIVER_TURN");
    }

    @Test
    @DisplayName("EXP-02: T+14일 정각(정리 작업 전)에 bob이 서명·거부하면 409 HANDOVER_EXPIRED, 서명 기록 변화 없음")
    void signAtExpiry() throws Exception {
        long id = startByBob();
        passExpiry();

        sign(BOB, id).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("HANDOVER_EXPIRED"));
        reject(BOB, id, "늦음").andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("HANDOVER_EXPIRED"));

        assertThat(instantColumn(id, "assignor_signed_at")).isNull();
        assertThat(column(id, "cancel_reason")).isNull();
    }

    @Test
    @DisplayName("EXP-03: 정리 작업 전에도 만료 시각에 정확히 진행 중이 아니다: 상세는 CANCELED·EXPIRED, bob 업로드 성공, carol의 S 조회 404, 그룹 삭제 성공")
    void notOngoingAtExpiry() throws Exception {
        long id = startByBob();
        Instant expiresAt = clock.instant().plus(EXPIRY);
        passExpiry();

        get(handoverUrl(id), ALICE).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELED"))
                .andExpect(jsonPath("$.currentSigner").doesNotExist())
                .andExpect(jsonPath("$.endedAt").value(expiresAt.toString()))
                .andExpect(jsonPath("$.cancellation.reason").value("EXPIRED"))
                .andExpect(jsonPath("$.cancellation.by").doesNotExist())
                .andExpect(jsonPath("$.cancellation.at").value(expiresAt.toString()));
        upload(BOB, s, file("late.txt", "x")).andExpect(status().is2xxSuccessful());
        get("/api/v1/spaces/" + s, CAROL).andExpect(status().isNotFound());
        post("/api/v1/groups/" + g + "/deletion", ALICE, body("\"confirmName\":\"G\"," + REAUTH))
                .andExpect(status().isNoContent());
    }

    @Test
    @DisplayName("EXP-04: 정리 작업은 만료된 진행 중 행을 CANCELED, cancel_reason=EXPIRED, canceled_by null, ended_at=T+14일, ongoing_receiver_id null로 바꾼다")
    void expiryJob() throws Exception {
        long id = startByBob();
        Instant expiresAt = clock.instant().plus(EXPIRY);
        passExpiry();
        clock.advance(Duration.ofMinutes(40));

        assertThat(expiryJob.run()).isEqualTo(1);

        assertExpiredRow(id, expiresAt);
    }

    @Test
    @DisplayName("EXP-05: 만료됐지만 정리 전인 행이 있을 때 bob이 새로 시작하면 성공하고, 같은 트랜잭션에서 이전 행이 EXPIRED로 정리된다. 진행 중은 새 건 1개")
    void restartCleansExpired() throws Exception {
        long old = startByBob();
        Instant expiresAt = clock.instant().plus(EXPIRY);
        passExpiry();

        long renewed = startOk(BOB, s, DAVE);

        assertExpiredRow(old, expiresAt);
        assertThat(stateOf(renewed)).isEqualTo("ASSIGNOR_TURN");
        assertThat(signingRows(s)).isEqualTo(1);
    }

    @Test
    @DisplayName("EXP-07: 완료·취소된 행과 기한 전 진행 중 행은 정리 작업이 건드리지 않는다. 두 번 실행해도 결과가 같다")
    void expiryJobTouchesOnlyOverdue() throws Exception {
        long overdue = startByBob();
        Instant expiresAt = clock.instant().plus(EXPIRY);
        long completed = startInNewSpace("A", CAROL);
        signOk(BOB, completed);
        signOk(CAROL, completed);
        signOk(ALICE, completed);
        long rejected = startInNewSpace("B", CAROL);
        rejectOk(BOB, rejected);
        clock.advance(Duration.ofDays(1));
        long ongoing = startInNewSpace("C", DAVE);
        clock.advance(EXPIRY.minusDays(1));

        assertThat(expiryJob.run()).isEqualTo(1);
        assertThat(expiryJob.run()).isZero();

        assertExpiredRow(overdue, expiresAt);
        assertThat(stateOf(completed)).isEqualTo("COMPLETED");
        assertThat(column(rejected, "cancel_reason")).isEqualTo("REJECTED");
        assertThat(stateOf(ongoing)).isEqualTo("ASSIGNOR_TURN");
        assertThat(longColumn(ongoing, "ongoing_receiver_id")).isEqualTo(dave);
    }

    @Test
    @DisplayName("EXP-08: 만료 시각에 정리 작업과 서명이 동시에 오면 서명은 409 HANDOVER_EXPIRED, 결과는 EXPIRED 하나")
    void expiryJobVersusSign() throws Exception {
        for (int round = 0; round < ROUNDS; round++) {
            clock.reset();
            long id = startInNewSpace("R" + round, CAROL);
            Instant expiresAt = clock.instant().plus(EXPIRY);
            passExpiry();

            List<Outcome> outcomes = race(() -> expiryJob.run(), () -> signAs(bob, id));

            assertThat(outcomes.get(0).succeeded()).as("round %d", round).isTrue();
            assertThat(outcomes.get(1).error()).as("round %d", round).isEqualTo(ErrorCode.HANDOVER_EXPIRED);
            assertExpiredRow(id, expiresAt);
        }
    }

    @Test
    @DisplayName("EXP-09: 정리할 행 3개 중 1개의 처리에서 예외가 나도 나머지 2개는 정리된다")
    void expiryJobContinuesAfterFailure() throws Exception {
        long first = startInNewSpace("A", CAROL);
        long failing = startInNewSpace("B", CAROL);
        long third = startInNewSpace("C", DAVE);
        Instant expiresAt = clock.instant().plus(EXPIRY);
        passExpiry();

        withFailingUpdate("handover", "OLD.id = " + failing, () -> assertThat(expiryJob.run()).isEqualTo(2));

        assertExpiredRow(first, expiresAt);
        assertExpiredRow(third, expiresAt);
        assertThat(stateOf(failing)).isEqualTo("ASSIGNOR_TURN");
    }

    @Test
    @DisplayName("EXP-11: 만료됐고 정리 전일 때 alice가 긴급 재지정(bob → dave)하면 성공. 이전 행은 EXPIRED(FORCED_REASSIGNMENT 아님), 변경 이력은 FORCED, bob 문서는 FORCED_REASSIGNMENT로 고정")
    void forcedReassignmentAfterExpiry() throws Exception {
        long id = startByBob();
        long documentId = draftId(s);
        Instant expiresAt = clock.instant().plus(EXPIRY);
        passExpiry();

        forceReassignTo(dave);

        assertExpiredRow(id, expiresAt);
        assertThat(assignmentChanges(s, "FORCED")).isEqualTo(1);
        assertThat(assigneeOf(s)).isEqualTo(dave);
        assertThat(jdbcTemplate.queryForObject("SELECT frozen_reason FROM handover_document WHERE id = ?",
                String.class, documentId)).isEqualTo("FORCED_REASSIGNMENT");
    }

    @Test
    @DisplayName("EXP-12: 만료됐고 정리 전일 때 carol의 그룹 이탈 / alice의 인수자 제거는 성공(500 아님). 이전 행 EXPIRED, ongoing_receiver_id null, 멤버 행 삭제")
    void receiverLeavesAfterExpiry() throws Exception {
        long leaving = startByBob();
        long removed = startInNewSpace("R", DAVE);
        Instant expiresAt = clock.instant().plus(EXPIRY);
        passExpiry();

        delete("/api/v1/groups/" + g + "/members/me", CAROL).andExpect(status().isNoContent());
        delete("/api/v1/groups/" + g + "/members/" + dave, ALICE).andExpect(status().isNoContent());

        assertExpiredRow(leaving, expiresAt);
        assertExpiredRow(removed, expiresAt);
        assertThat(count("SELECT count(*) FROM group_member WHERE group_id = ? AND user_id IN (?, ?)", g, carol, dave))
                .isZero();
    }

    @Test
    @DisplayName("EXP-13: 만료됐고 정리 전일 때 carol이 탈퇴하면 성공(500 아님), 이전 행 EXPIRED")
    void receiverWithdrawsAfterExpiry() throws Exception {
        long id = startByBob();
        Instant expiresAt = clock.instant().plus(EXPIRY);
        passExpiry();

        withdraw(CAROL).andExpect(status().isNoContent());

        assertExpiredRow(id, expiresAt);
    }

    @Test
    @DisplayName("EXP-14: EXP-11~13처럼 다른 경로가 정리한 뒤 정리 작업을 실행하거나 같은 경로를 다시 실행해도 변화 없음, ended_at 그대로")
    void cleanupIsIdempotent() throws Exception {
        long id = startByBob();
        Instant expiresAt = clock.instant().plus(EXPIRY);
        passExpiry();
        forceReassignTo(dave);
        clock.advance(Duration.ofHours(2));

        assertThat(expiryJob.run()).isZero();
        forceReassignTo(bob);

        assertExpiredRow(id, expiresAt);
        assertThat(count("SELECT count(*) FROM handover WHERE space_id = ?", s)).isEqualTo(1);
    }

    @Test
    @DisplayName("EXP-15: 기한 전 진행 중이면 carol의 탈퇴 / 그룹 이탈은 409이고, 만료 정리가 기한 전 행을 건드리지 않는다")
    void notExpiredYet() throws Exception {
        long id = startByBob();
        clock.advance(EXPIRY.minusSeconds(1));

        withdraw(CAROL).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("WITHDRAWAL_BLOCKED"));
        delete("/api/v1/groups/" + g + "/members/me", CAROL).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("MEMBER_HAS_RESPONSIBILITY"));

        assertThat(stateOf(id)).isEqualTo("ASSIGNOR_TURN");
        assertThat(longColumn(id, "ongoing_receiver_id")).isEqualTo(carol);
    }
}
