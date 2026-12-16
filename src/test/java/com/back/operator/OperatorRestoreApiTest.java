package com.back.operator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.back.common.error.ErrorCode;
import com.back.operator.api.OperatorDto;
import com.back.support.OperatorActionTestSupport;
import com.back.user.application.UserService;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * 보관 중인 그룹·스페이스의 복구 (TEST_SPEC 10장 OPS-110~123, 정책 10.7 제2항·제3항, 2.6, 이슈 #44).
 */
class OperatorRestoreApiTest extends OperatorActionTestSupport {

    @Autowired
    UserService userService;

    private long ownerOf(long groupId) {
        return count("SELECT owner_id FROM groups WHERE id = ?", groupId);
    }

    private long memberCount(long groupId) {
        return count("SELECT count(*) FROM group_member WHERE group_id = ?", groupId);
    }

    private String invitationStatus(long groupId, String email) {
        return jdbcTemplate.queryForObject("SELECT status FROM invitation WHERE group_id = ? AND email = ?",
                String.class, groupId, email);
    }

    private String deletionRequestStatus(long spaceId) {
        return jdbcTemplate.queryForObject(
                "SELECT status FROM space_deletion_request WHERE space_id = ? ORDER BY id DESC LIMIT 1",
                String.class, spaceId);
    }

    /** OWNER 혼자 S2(담당자 없음)를 삭제한다. 삭제 시각 */
    private Instant deleteS2Alone() throws Exception {
        requestDeletionOk(ALICE, s2);
        Instant at = deletedAt("space", s2);
        assertThat(at).as("S2 삭제됨").isNotNull();
        return at;
    }

    /** S2 담당 carol, alice가 요청하고 carol이 승인해 삭제한다. 삭제 시각 */
    private Instant deleteS2WithCarol() throws Exception {
        assign(alice, s2, carol);
        requestDeletionOk(ALICE, s2);
        approveDeletion(CAROL, s2).andExpect(status().is2xxSuccessful());
        Instant at = deletedAt("space", s2);
        assertThat(at).as("S2 삭제됨").isNotNull();
        return at;
    }

    // --- 그룹 복구 ---

    @Test
    @DisplayName("OPS-110: 보관 10일째 G를 복구하면 204. 멤버·OWNER·스페이스가 돌아오고, 초대·삭제 요청은 돌아오지 않는다. 운영 기록 1행, 멤버 4명에게 GROUP_RESTORED")
    void restoreGroup() throws Exception {
        // 근거: 정책 10.7 제2항, 2.6 제3항, 11.1
        // given
        invite(ALICE, g, MALLORY);
        requestDeletionOk(ALICE, s);
        deleteGroupOk(g, "G");
        assertThat(invitationStatus(g, MALLORY)).isEqualTo("CANCELED");
        assertThat(deletionRequestStatus(s)).isEqualTo("INVALIDATED");
        clock.advance(Duration.ofDays(10));
        clearNotifications();

        // when
        restoreGroup(g).andExpect(status().isNoContent());

        // then
        assertThat(deletedAt("groups", g)).isNull();
        assertThat(memberCount(g)).isEqualTo(4);
        assertThat(ownerOf(g)).isEqualTo(alice);
        get("/api/v1/spaces/" + s, BOB).andExpect(status().isOk());
        get("/api/v1/spaces/" + s2, ALICE).andExpect(status().isOk());
        assertThat(invitationStatus(g, MALLORY)).isEqualTo("CANCELED");
        assertThat(deletionRequestStatus(s)).isEqualTo("INVALIDATED");
        assertOperationLog("GROUP_RESTORED", "GROUP", g, REASON, op1);
        for (long member : List.of(alice, bob, carol, dave)) {
            assertThat(notificationRows(member, "GROUP_RESTORED")).as("멤버 %d", member).isEqualTo(1);
        }
        assertThat(notificationRows(mallory)).isZero();
    }

    @Test
    @DisplayName("OPS-110a: 복구한 G 행의 updated_at은 지금, updated_by는 op1 (감사 필드가 기존 방식대로)")
    void restoreStampsAuditFields() {
        // 근거: AGENTS 엔티티 규약(감사 필드), 이슈 #44 BaseEntity.restore
        // given
        archiveGroupRow(g, clock.instant());
        OperatorDto.ActionReq req = validReq();

        // when
        as(op1, () -> { actionService.restoreGroup(op1, g, req); return null; });

        // then
        assertThat(jdbcTemplate.queryForObject("SELECT updated_at FROM groups WHERE id = ?", Timestamp.class, g)
                .toInstant()).isEqualTo(clock.instant());
        assertThat(count("SELECT updated_by FROM groups WHERE id = ?", g)).isEqualTo(op1);
    }

    @Test
    @DisplayName("OPS-111: 그룹 삭제 전에 따로 삭제한 S2는 그룹을 복구해도 삭제 상태(deleted_at = 그때) 그대로다")
    void separatelyDeletedSpaceStaysDeleted() throws Exception {
        // 근거: 정책 2.6 제3항, 10.7 제2항
        // given
        Instant t1 = deleteS2Alone();
        clock.advance(Duration.ofDays(1));
        deleteGroupOk(g, "G");

        // when
        restoreGroup(g).andExpect(status().isNoContent());

        // then
        assertThat(deletedAt("space", s2)).isEqualTo(t1);
        get("/api/v1/spaces/" + s2, ALICE).andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("OPS-112: 보관한 때부터 30일 − 1초에 복구하면 204")
    void restoreJustBeforeRetentionEnds() throws Exception {
        // 근거: 정책 2.6 제1항, 이슈 #44 "복구 기한 판정"
        // given
        Instant t = clock.instant();
        archiveGroupRow(g, t);
        requestAt(t.plus(RETENTION).minusSeconds(1));

        // when / then
        restoreGroup(g).andExpect(status().isNoContent());
        assertThat(deletedAt("groups", g)).isNull();
    }

    @Test
    @DisplayName("OPS-112: 보관한 때부터 정확히 30일이면 정리 작업이 아직 돌지 않았어도 409 RESTORE_PERIOD_ENDED, G2 그대로")
    void restoreAtRetentionEnd() throws Exception {
        // 근거: 정책 2.6 제1항, 이슈 #44 "복구 기한 판정"
        // given
        long g2 = createGroup(alice, "G2");
        Instant t = clock.instant();
        archiveGroupRow(g2, t);
        requestAt(t.plus(RETENTION));

        // when / then
        restoreGroup(g2).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("RESTORE_PERIOD_ENDED"));
        assertThat(deletedAt("groups", g2)).isEqualTo(t);
        assertThat(operationLogCount()).isZero();
    }

    @Test
    @DisplayName("OPS-113: 보관 중에 OWNER alice가 탈퇴한 G는 409 RESTORE_OWNER_WITHDRAWN. G 보관 그대로, 운영 기록 없음")
    void ownerWithdrawnGroupIsNotRestored() throws Exception {
        // 근거: 정책 2.6 제5항, 10.7 제2항
        // given
        deleteGroupOk(g, "G");
        withdraw(ALICE).andExpect(status().is2xxSuccessful());

        // when / then
        restoreGroup(g).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("RESTORE_OWNER_WITHDRAWN"));
        assertThat(deletedAt("groups", g)).isNotNull();
        assertThat(operationLogCount()).isZero();
    }

    @Test
    @DisplayName("OPS-113: OWNER가 탈퇴했고 보관 기간도 지났으면 409 RESTORE_PERIOD_ENDED (기한 검사가 먼저)")
    void periodCheckComesBeforeOwnerCheck() throws Exception {
        // 근거: 이슈 #44 "409 검사 순서" C1
        // given
        deleteGroupOk(g, "G");
        Instant t = deletedAt("groups", g);
        withdraw(ALICE).andExpect(status().is2xxSuccessful());
        requestAt(t.plus(RETENTION));

        // when / then
        restoreGroup(g).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("RESTORE_PERIOD_ENDED"));
        assertThat(deletedAt("groups", g)).isNotNull();
        assertThat(operationLogCount()).isZero();
    }

    @Test
    @DisplayName("OPS-114: 보관 중에 dave가 탈퇴했으면 복구 204, dave는 멤버가 아니고(멤버 3명) alice OWNER 그대로, dave에게 알림 없음")
    void withdrawnMemberIsNotRestored() throws Exception {
        // 근거: 정책 2.6 제4항
        // given
        deleteGroupOk(g, "G");
        withdraw(DAVE).andExpect(status().is2xxSuccessful());
        clearNotifications();

        // when
        restoreGroup(g).andExpect(status().isNoContent());

        // then
        assertThat(memberCount(g)).isEqualTo(3);
        assertThat(isMember(g, dave)).isFalse();
        assertThat(ownerOf(g)).isEqualTo(alice);
        assertThat(notificationRows(dave)).isZero();
    }

    @Test
    @DisplayName("OPS-115: 보관 중에 S 담당자 bob이 탈퇴했으면 복구 204, S 담당자 없음(복합 FK 위반 없음)")
    void withdrawnAssigneeLeavesSpaceEmpty() throws Exception {
        // 근거: 정책 2.6 제4항
        // given
        deleteGroupOk(g, "G");
        withdraw(BOB).andExpect(status().is2xxSuccessful());

        // when
        restoreGroup(g).andExpect(status().isNoContent());

        // then
        assertThat(assigneeOf(s)).isNull();
        assertThat(deletedAt("space", s)).isNull();
    }

    @Test
    @DisplayName("OPS-116: 활성 G를 C1, 활성 S를 C2로 복구하면 409 NOT_ARCHIVED ×2")
    void activeTargetsAreNotArchived() throws Exception {
        // 근거: 정책 10.7 제2항·제3항
        // when / then
        restoreGroup(g).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("NOT_ARCHIVED"));
        restoreSpace(s).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("NOT_ARCHIVED"));
        assertThat(operationLogCount()).isZero();
    }

    // --- 스페이스 복구 ---

    @Test
    @DisplayName("OPS-117: 따로 삭제한 S2(담당 carol)를 30일 − 1초에 복구하면 204. 담당자 carol, 승인된 삭제 요청 APPROVED 그대로, alice·carol에게 SPACE_RESTORED")
    void restoreSpace() throws Exception {
        // 근거: 정책 10.7 제3항, 11.1
        // given
        Instant t = deleteS2WithCarol();
        clearNotifications();
        requestAt(t.plus(RETENTION).minusSeconds(1));

        // when
        restoreSpace(s2).andExpect(status().isNoContent());

        // then
        assertThat(deletedAt("space", s2)).isNull();
        get("/api/v1/spaces/" + s2, CAROL).andExpect(status().isOk());
        assertThat(assigneeOf(s2)).isEqualTo(carol);
        assertThat(deletionRequestStatus(s2)).isEqualTo("APPROVED");
        assertOperationLog("SPACE_RESTORED", "SPACE", s2, REASON, op1);
        assertThat(notificationRows(alice, "SPACE_RESTORED")).isEqualTo(1);
        assertThat(notificationRows(carol, "SPACE_RESTORED")).isEqualTo(1);
        assertThat(notificationRows(bob)).isZero();
    }

    @Test
    @DisplayName("OPS-117a: OWNER alice가 담당자를 겸한 S4를 복구하면 alice에게 SPACE_RESTORED 1개")
    void ownerAssigneeGetsOneNotification() throws Exception {
        // 근거: 정책 11.1 제2항 (한 가지 일로 같은 사람에게 두 번 알리지 않는다)
        // given
        long s4 = createSpace(alice, g, "S4");
        assign(alice, s4, alice);
        requestDeletionOk(ALICE, s4);
        assertThat(deletedAt("space", s4)).isNotNull();
        clearNotifications();

        // when
        restoreSpace(s4).andExpect(status().isNoContent());

        // then
        assertThat(notificationRows(alice, "SPACE_RESTORED")).isEqualTo(1);
    }

    @Test
    @DisplayName("OPS-118: 그룹이 보관 중이면 따로 삭제한 S2 / 함께 숨은 S / 기한이 지난 S2 모두 409 GROUP_ARCHIVED (그룹 보관이 먼저)")
    void groupMustBeRestoredFirst() throws Exception {
        // 근거: 정책 10.7 제3항, 이슈 #44 "409 검사 순서" C2
        // given
        Instant t = deleteS2Alone();
        deleteGroupOk(g, "G");

        // when / then
        restoreSpace(s2).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("GROUP_ARCHIVED"));
        restoreSpace(s).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("GROUP_ARCHIVED"));
        requestAt(t.plus(RETENTION));
        restoreSpace(s2).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("GROUP_ARCHIVED"));
        assertThat(operationLogCount()).isZero();
    }

    @Test
    @DisplayName("OPS-119: 따로 삭제한 S2의 담당 carol이 그룹에서 나간 뒤 복구하면 204, 담당자 없음, alice에게만 SPACE_RESTORED")
    void leftAssigneeIsNotRestored() throws Exception {
        // 근거: 정책 10.7 제3항, 2.3 (이탈 때 보관 스페이스 담당을 비움)
        // given
        deleteS2WithCarol();
        leaveOk(CAROL, g);
        clearNotifications();

        // when
        restoreSpace(s2).andExpect(status().isNoContent());

        // then
        assertThat(assigneeOf(s2)).isNull();
        assertThat(notificationRows(alice, "SPACE_RESTORED")).isEqualTo(1);
        assertThat(notificationRows(carol)).isZero();
    }

    @Test
    @DisplayName("OPS-120: 따로 삭제한 S2를 정확히 30일에 복구하면 409 RESTORE_PERIOD_ENDED")
    void spaceRetentionEnded() throws Exception {
        // 근거: 정책 2.6 제1항, 10.7 제3항
        // given
        Instant t = deleteS2Alone();
        requestAt(t.plus(RETENTION));

        // when / then
        restoreSpace(s2).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("RESTORE_PERIOD_ENDED"));
        assertThat(deletedAt("space", s2)).isEqualTo(t);
    }

    // --- 동시성 ---

    @Test
    @DisplayName("OPS-121: 두 스레드가 G를 동시에 복구하면 하나는 성공, 하나는 409 NOT_ARCHIVED. 운영 기록 1행, 받는 사람당 알림 1개")
    void concurrentGroupRestore() throws Exception {
        // 근거: 이슈 #44 "잠금 순서" (그룹 FOR UPDATE)
        // given
        archiveGroupRow(g, clock.instant());
        OperatorDto.ActionReq first = validReq();
        OperatorDto.ActionReq second = recoveryReq(0);

        // when
        List<Outcome> outcomes = race(
                () -> as(op1, () -> { actionService.restoreGroup(op1, g, first); return "ok"; }),
                () -> as(op1, () -> { actionService.restoreGroup(op1, g, second); return "ok"; }));

        // then
        assertThat(outcomes).filteredOn(Outcome::succeeded).hasSize(1);
        assertThat(outcomes).filteredOn(o -> !o.succeeded()).extracting(Outcome::error)
                .containsExactly(ErrorCode.valueOf("NOT_ARCHIVED"));
        assertThat(operationLogCount("GROUP_RESTORED")).isEqualTo(1);
        assertThat(notificationRows(alice, "GROUP_RESTORED")).isEqualTo(1);
        assertThat(notificationRows(bob, "GROUP_RESTORED")).isEqualTo(1);
    }

    @Test
    @DisplayName("OPS-121: 두 스레드가 S2를 동시에 복구하면 하나는 성공, 하나는 409 NOT_ARCHIVED. 운영 기록 1행")
    void concurrentSpaceRestore() throws Exception {
        // 근거: 이슈 #44 "잠금 순서" (그룹 → 스페이스 FOR UPDATE)
        // given
        deleteS2Alone();
        clearNotifications();
        OperatorDto.ActionReq first = validReq();
        OperatorDto.ActionReq second = recoveryReq(0);

        // when
        List<Outcome> outcomes = race(
                () -> as(op1, () -> { actionService.restoreSpace(op1, s2, first); return "ok"; }),
                () -> as(op1, () -> { actionService.restoreSpace(op1, s2, second); return "ok"; }));

        // then
        assertThat(outcomes).filteredOn(Outcome::succeeded).hasSize(1);
        assertThat(outcomes).filteredOn(o -> !o.succeeded()).extracting(Outcome::error)
                .containsExactly(ErrorCode.valueOf("NOT_ARCHIVED"));
        assertThat(operationLogCount("SPACE_RESTORED")).isEqualTo(1);
        assertThat(notificationRows(alice, "SPACE_RESTORED")).isEqualTo(1);
    }

    @Test
    @DisplayName("OPS-122: 기한 직전 복구가 그룹 잠금을 쥔 동안 영구 삭제 작업이 돌면, 작업은 잠금을 기다린 뒤 기한을 다시 확인해 복구된 G·S를 지우지 않는다")
    void purgeRechecksAfterLock() throws Exception {
        // 근거: 이슈 #44 "영구 삭제 작업의 잠금" (PurgeServiceImpl이 잠근 뒤 deleted_at <= cutoff를 다시 확인)
        // given
        Instant t = clock.instant();
        archiveGroupRow(g, t);
        requestAt(t.plus(RETENTION).minusMillis(1));
        OperatorDto.ActionReq req = new OperatorDto.ActionReq(REASON,
                new OperatorDto.ReauthCode(nextCode(op1Secret)));
        CountDownLatch restored = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);

        // when: 복구가 커밋 전에 멈춘다(바깥 트랜잭션이 잠금을 쥔다)
        CompletableFuture<Void> restore = CompletableFuture.runAsync(() -> transactionTemplate.executeWithoutResult(tx -> {
            as(op1, () -> { actionService.restoreGroup(op1, g, req); return null; });
            restored.countDown();
            try {
                release.await(10, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }));
        assertThat(restored.await(10, TimeUnit.SECONDS)).as("복구가 잠금을 쥔 채 멈춤").isTrue();
        clock.advance(Duration.ofMillis(1));
        CompletableFuture<?> purge = CompletableFuture.supplyAsync(() -> purgeService.purgeExpired());
        awaitLockWaiter();
        release.countDown();
        restore.get(10, TimeUnit.SECONDS);
        purge.get(10, TimeUnit.SECONDS);

        // then
        assertThat(rowExists("groups", g)).isTrue();
        assertThat(deletedAt("groups", g)).isNull();
        assertThat(rowExists("space", s)).isTrue();
    }

    @Test
    @DisplayName("OPS-122a: 기한이 지난 G를 영구 삭제 작업과 동시에 복구하면 복구는 409 RESTORE_PERIOD_ENDED나 404 NOT_FOUND이고 204는 없다. G는 영구 삭제됨")
    void restoreRacingPurgeAfterRetention() throws Exception {
        // 근거: 이슈 #44 "복구 기한 판정", "영구 삭제 작업의 잠금"
        // given
        Instant t = clock.instant();
        archiveGroupRow(g, t);
        requestAt(t.plus(RETENTION).plusSeconds(1));
        OperatorDto.ActionReq req = new OperatorDto.ActionReq(REASON,
                new OperatorDto.ReauthCode(nextCode(op1Secret)));

        // when
        List<Outcome> outcomes = race(
                () -> purgeService.purgeExpired(),
                () -> as(op1, () -> { actionService.restoreGroup(op1, g, req); return "restored"; }));

        // then
        assertThat(outcomes.get(0).succeeded()).isTrue();
        assertThat(outcomes.get(1).succeeded()).as("복구 204가 나오지 않는다").isFalse();
        assertThat(outcomes.get(1).error()).isIn(ErrorCode.valueOf("RESTORE_PERIOD_ENDED"), ErrorCode.NOT_FOUND);
        assertThat(rowExists("groups", g)).isFalse();
    }

    @Test
    @DisplayName("OPS-123: alice의 탈퇴가 커밋 전에 멈춘 동안 G를 복구하면, 탈퇴 커밋을 기다린 뒤 409 RESTORE_OWNER_WITHDRAWN. 교착 없음")
    void restoreWaitsForOwnerWithdrawal() throws Exception {
        // 근거: 이슈 #44 "OWNER 탈퇴 판정" (그룹 잠금 뒤 OWNER users 행 FOR SHARE)
        // given
        deleteGroupOk(g, "G");
        OperatorDto.ActionReq req = validReq();
        CountDownLatch withdrawn = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        CompletableFuture<Void> withdrawal = CompletableFuture.runAsync(() -> transactionTemplate.executeWithoutResult(tx -> {
            as(alice, () -> { userService.withdraw(alice, PASSWORD, null); return null; });
            withdrawn.countDown();
            try {
                release.await(10, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }));
        assertThat(withdrawn.await(10, TimeUnit.SECONDS)).as("탈퇴가 users 갱신 뒤 멈춤").isTrue();

        // when
        CompletableFuture<Throwable> restore = CompletableFuture.supplyAsync(() -> {
            try {
                as(op1, () -> { actionService.restoreGroup(op1, g, req); return null; });
                return null;
            } catch (Throwable e) {
                return e;
            }
        });
        awaitLockWaiter();
        release.countDown();
        withdrawal.get(10, TimeUnit.SECONDS);

        // then
        assertThat(errorCode(restore.get(10, TimeUnit.SECONDS))).isEqualTo("RESTORE_OWNER_WITHDRAWN");
        assertThat(deletedAt("groups", g)).isNotNull();
    }

    @Test
    @DisplayName("OPS-123a: G 복구가 커밋 전에 멈춘 동안 alice가 탈퇴하면, 복구 커밋을 기다린 뒤 409 WITHDRAWAL_BLOCKED. G는 활성, alice는 탈퇴하지 않음")
    void withdrawalWaitsForRestore() throws Exception {
        // 근거: 정책 2.6 제5항, 7.8 제1항. Gemini PR 리뷰(복구 뒤 OWNER 탈퇴 경합)
        // given
        deleteGroupOk(g, "G");
        OperatorDto.ActionReq req = validReq();
        CountDownLatch restored = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        CompletableFuture<Void> restore = CompletableFuture.runAsync(() -> transactionTemplate.executeWithoutResult(tx -> {
            as(op1, () -> { actionService.restoreGroup(op1, g, req); return null; });
            restored.countDown();
            try {
                release.await(10, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }));
        assertThat(restored.await(10, TimeUnit.SECONDS)).as("복구가 커밋 전에 멈춤").isTrue();

        // when
        CompletableFuture<Throwable> withdrawal = CompletableFuture.supplyAsync(() -> {
            try {
                as(alice, () -> { userService.withdraw(alice, PASSWORD, null); return null; });
                return null;
            } catch (Throwable e) {
                return e;
            }
        });
        awaitLockWaiter();
        release.countDown();
        restore.get(10, TimeUnit.SECONDS);

        // then
        assertThat(errorCode(withdrawal.get(10, TimeUnit.SECONDS))).isEqualTo("WITHDRAWAL_BLOCKED");
        assertThat(deletedAt("groups", g)).isNull();
        assertThat(deletedAt("users", alice)).isNull();
    }
}
