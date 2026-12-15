package com.back.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.back.auth.api.AuthDto;
import com.back.group.api.GroupDto;
import com.back.support.NotificationTestSupport;
import com.back.user.domain.User;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;

/**
 * 알림 발행: 일마다 누가 어떤 알림을 받는가 (정책 11.1, 이슈 #39 "이벤트별 받는 사람", TEST_SPEC 11.1).
 * 행위자는 언제나 빠지고, 같은 사람은 한 번만 받는다.
 */
class NotificationPublishApiTest extends NotificationTestSupport {

    private static final String INVITED = "INVITED";
    private static final String ASSIGNED = "ASSIGNED";
    private static final String UNASSIGNED = "UNASSIGNED";
    private static final String CANCELLED = "HANDOVER_CANCELLED";
    private static final String TURN = "SIGNATURE_TURN";
    private static final String STARTED = "HANDOVER_STARTED";
    private static final String EXPIRING = "HANDOVER_EXPIRING";
    private static final String DELETION_EXPIRED = "SPACE_DELETION_EXPIRED";
    private static final String MEMBER_LEFT = "MEMBER_LEFT";
    private static final String GROUP_DELETED = "GROUP_DELETED";
    private static final String INVITATION_CANCELLED = "INVITATION_CANCELLED";
    private static final String DELETION_WITHDRAWN = "SPACE_DELETION_WITHDRAWN";

    // --- 초대·담당자 ---

    @Test
    @DisplayName("NTF-01: G 밖의 erin을 초대하면 erin에게 INVITED(이동 대상 초대, G 이름). alice는 없음, 메일 할 일 없음, 초대 메일은 1통")
    void invited() throws Exception {
        long erin = createUser(ERIN, "에린", null);

        long invitation = invite(ALICE, g, ERIN);

        Map<String, Object> n = only(ERIN, INVITED);
        assertTarget(n, "INVITATION", invitation);
        assertThat(message(n)).contains("'G' 그룹");
        assertThat(notificationRows(alice)).isZero();
        assertThat(mailJobs(erin)).isZero();
        assertThat(mailsTo(ERIN)).hasSize(1);
    }

    @Test
    @DisplayName("NTF-01a: 가입하지 않은 이메일 / 인증 대기 계정의 이메일 / 운영자 계정 이메일로 초대하면 알림 0건, 초대는 201")
    void invitedWithoutActiveAccount() throws Exception {
        userRepository.saveAndFlush(User.pending(User.normalizeEmail("pending@example.com"),
                passwordEncoder.encode(PASSWORD), "대기", null));
        createOperator("op@example.com");

        invite(ALICE, g, "nobody@example.com");
        invite(ALICE, g, "pending@example.com");
        invite(ALICE, g, "op@example.com");

        assertThat(allNotificationRows()).isZero();
    }

    @Test
    @DisplayName("NTF-01b: 다시 초대하면 INVITED 2건, 맨 위가 새 초대를 가리킨다")
    void reinvited() throws Exception {
        createUser(ERIN, "에린", null);
        invite(ALICE, g, ERIN);

        long second = invite(ALICE, g, ERIN);

        List<Map<String, Object>> invited = ofType(ERIN, INVITED);
        assertThat(invited).hasSize(2);
        assertTarget(invited.getFirst(), "INVITATION", second);
    }

    @Test
    @DisplayName("NTF-02: 담당자 없는 S5에 bob 지정이면 bob ASSIGNED(이동 대상 S5), S6에 자신 지정이면 alice 없음")
    void assigned() throws Exception {
        long s5 = createSpace(alice, g, "S5");
        long s6 = createSpace(alice, g, "S6");

        put("/api/v1/spaces/" + s5 + "/assignee", ALICE, body("\"userId\":" + bob)).andExpect(status().isOk());
        put("/api/v1/spaces/" + s6 + "/assignee", ALICE, body("\"userId\":" + alice)).andExpect(status().isOk());

        assertTarget(only(BOB, ASSIGNED), "SPACE", s5);
        assertThat(notificationRows(alice)).isZero();
    }

    @Test
    @DisplayName("NTF-02a: 긴급 재지정으로 공석이 된 S에 dave를 지정(REFILL)하면 dave ASSIGNED 1건")
    void assignedOnRefill() throws Exception {
        forceReassignTo(null);
        clearNotifications();

        assign(alice, s, dave);

        only(DAVE, ASSIGNED);
    }

    @Test
    @DisplayName("NTF-03: RECEIVER_TURN에서 dave로 긴급 재지정: bob UNASSIGNED만, dave ASSIGNED, carol 취소(긴급 재지정, 대상 없음), alice 없음")
    void forcedReassignmentDuringHandover() throws Exception {
        long id = startByBob();
        signOk(BOB, id);
        clearNotifications();

        forceReassignTo(dave);

        assertNoTarget(only(BOB, UNASSIGNED));
        assertThat(ofType(BOB, CANCELLED)).isEmpty();
        only(DAVE, ASSIGNED);
        Map<String, Object> cancelled = only(CAROL, CANCELLED);
        assertThat(message(cancelled)).contains("긴급 재지정으로");
        assertNoTarget(cancelled);
        assertThat(notificationRows(alice)).isZero();
    }

    @Test
    @DisplayName("NTF-03a: 진행 중 인계 없이 공석으로 긴급 재지정하면 bob UNASSIGNED 1건뿐")
    void forcedReassignmentToVacancy() throws Exception {
        forceReassignTo(null);

        only(BOB, UNASSIGNED);
        assertThat(allNotificationRows()).isOne();
    }

    @Test
    @DisplayName("NTF-03b: alice가 담당자인 스페이스를 dave로 긴급 재지정하면 dave ASSIGNED, alice 없음")
    void forcedReassignmentFromActor() throws Exception {
        long s5 = createSpace(alice, g, "S5");
        assign(alice, s5, alice);
        clearNotifications();

        forceReassign(s5, dave);

        only(DAVE, ASSIGNED);
        assertThat(notificationRows(alice)).isZero();
        assertThat(allNotificationRows()).isOne();
    }

    @Test
    @DisplayName("NTF-03c: RECEIVER_TURN에서 기존 인수자 carol로 긴급 재지정하면 carol ASSIGNED만, bob UNASSIGNED만")
    void forcedReassignmentToReceiver() throws Exception {
        long id = startByBob();
        signOk(BOB, id);
        clearNotifications();

        forceReassignTo(carol);

        assertThat(types(CAROL)).containsExactly(ASSIGNED);
        assertThat(types(BOB)).containsExactly(UNASSIGNED);
    }

    @Test
    @DisplayName("NTF-03d: 기한이 지난(정리 전) 인계가 있는 S를 dave로 긴급 재지정: carol 취소(기한 만료로), bob UNASSIGNED만, dave ASSIGNED, alice 없음")
    void forcedReassignmentAfterExpiry() throws Exception {
        long id = startByBob();
        signOk(BOB, id);
        passExpiry();
        clearNotifications();

        forceReassignTo(dave);

        Map<String, Object> cancelled = only(CAROL, CANCELLED);
        assertThat(message(cancelled)).contains("기한 만료로");
        assertNoTarget(cancelled);
        assertThat(types(BOB)).containsExactly(UNASSIGNED);
        only(DAVE, ASSIGNED);
        assertThat(notificationRows(alice)).isZero();
    }

    // --- OWNER 양도 ---

    @Test
    @DisplayName("NTF-04: OWNER 양도: dave OWNER_TRANSFERRED(이동 대상 G), alice 없음, 메일 할 일 없음")
    void ownerTransferred() throws Exception {
        transferOk(dave);

        assertTarget(only(DAVE, "OWNER_TRANSFERRED"), "GROUP", g);
        assertThat(notificationRows(alice)).isZero();
        assertThat(allMailJobs()).isZero();
    }

    @Test
    @DisplayName("NTF-04a: S 인계가 ADMIN_TURN, S2 인계가 RECEIVER_TURN일 때 양도: dave에게 양도 1건 + S 인계 서명 차례 1건 + 메일 할 일 1건")
    void ownerTransferredDuringAdminTurn() throws Exception {
        long id = toAdminTurn();
        long other = startInS2();
        signOk(ERIN, other);
        clearNotifications();

        transferOk(dave);

        only(DAVE, "OWNER_TRANSFERRED");
        assertTarget(only(DAVE, TURN), "HANDOVER", id);
        assertThat(notificationRows(dave)).isEqualTo(2);
        assertThat(mailJobs(dave)).isOne();
    }

    @Test
    @DisplayName("NTF-04b: NTF-04a에서 dave의 알림 메일이 꺼져 있으면 알림 2건, 메일 할 일 0건")
    void ownerTransferredWithMailOff() throws Exception {
        toAdminTurn();
        setMailEnabled(dave, false);
        clearNotifications();

        transferOk(dave);

        assertThat(notificationRows(dave)).isEqualTo(2);
        assertThat(mailJobs(dave)).isZero();
    }

    @Test
    @DisplayName("NTF-04d: ADMIN_TURN 두 건 중 기한이 지난 S2 인계에는 서명 차례 알림을 만들지 않는다")
    void ownerTransferredSkipsExpiredAdminTurn() throws Exception {
        long expired = startInS2();
        signOk(ERIN, expired);
        signOk(FRANK, expired);
        clock.advance(EXPIRY.minusDays(1));
        long id = toAdminTurn();
        clock.advance(Duration.ofDays(1));
        clearNotifications();

        transferOk(dave);

        assertTarget(only(DAVE, TURN), "HANDOVER", id);
        assertThat(mailJobs(dave)).isOne();
    }

    @Test
    @DisplayName("NTF-04c: 양도의 본인 재확인이 실패하면 기존 오류, dave 알림·메일 할 일 0건")
    void ownerTransferFailureRollsBack() throws Exception {
        toAdminTurn();
        clearNotifications();

        post("/api/v1/groups/" + g + "/owner-transfer", ALICE,
                body("\"userId\":" + dave + ",\"reauth\":{\"password\":\"wrong-password-1\"}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("REAUTH_FAILED"));

        assertThat(notificationRows(dave)).isZero();
        assertThat(mailJobs(dave)).isZero();
    }

    // --- 스페이스 삭제 요청 ---

    @Test
    @DisplayName("NTF-05: alice가 삭제 요청하면 bob이, (철회 뒤) bob이 요청하면 alice가 SPACE_DELETION_REQUESTED를 받는다. 요청자는 없음")
    void deletionRequested() throws Exception {
        requestDeletionOk(ALICE, s);

        Map<String, Object> toBob = only(BOB, "SPACE_DELETION_REQUESTED");
        assertThat(message(toBob)).contains("앨리스님이");
        assertTarget(toBob, "SPACE", s);
        assertThat(notificationRows(alice)).isZero();

        delete("/api/v1/spaces/" + s + "/deletion-request", ALICE).andExpect(status().isNoContent());
        requestDeletionOk(BOB, s);

        Map<String, Object> toAlice = only(ALICE, "SPACE_DELETION_REQUESTED");
        assertThat(message(toAlice)).contains("밥님이");
        assertTarget(toAlice, "SPACE", s);
        assertThat(notificationRows(bob, "SPACE_DELETION_REQUESTED")).as("요청한 사람은 자기 요청 알림을 받지 않는다").isOne();
    }

    @Test
    @DisplayName("NTF-05a: 담당자 없는 S5 / alice가 담당자인 S6은 바로 삭제되어 알림 0건")
    void immediateDeletion() throws Exception {
        long s5 = createSpace(alice, g, "S5");
        long s6 = createSpace(alice, g, "S6");
        assign(alice, s6, alice);
        clearNotifications();

        requestDeletionOk(ALICE, s5);
        requestDeletionOk(ALICE, s6);

        assertThat(allNotificationRows()).isZero();
    }

    // --- 인계 ---

    @Test
    @DisplayName("NTF-06: bob이 인계를 시작하면 carol·alice HANDOVER_STARTED(이동 대상 인계, 밥 → 캐럴). bob 없음, 메일 할 일 0건")
    void handoverStarted() throws Exception {
        long id = startByBob();

        for (String email : List.of(CAROL, ALICE)) {
            Map<String, Object> n = only(email, STARTED);
            assertTarget(n, "HANDOVER", id);
            assertThat(message(n)).contains("밥 → 캐럴");
        }
        assertThat(notificationRows(bob)).isZero();
        assertThat(allMailJobs()).isZero();
    }

    @Test
    @DisplayName("NTF-06a: alice가 담당자인 S5에서 alice가 carol에게 인계를 시작하면 carol만 받는다")
    void handoverStartedByOwner() throws Exception {
        long s5 = createSpace(alice, g, "S5");
        assign(alice, s5, alice);
        readyDocument(ALICE, s5);
        clearNotifications();

        startOk(ALICE, s5, CAROL);

        only(CAROL, STARTED);
        assertThat(notificationRows(alice)).isZero();
    }

    @Test
    @DisplayName("NTF-06b: bob이 alice(OWNER)를 인수자로 시작하면 alice는 HANDOVER_STARTED 1건만")
    void handoverStartedToOwner() throws Exception {
        readyDocument();

        startOk(BOB, s, ALICE);

        assertThat(notificationRows(alice, STARTED)).isOne();
    }

    @Test
    @DisplayName("NTF-07: bob 서명 뒤 carol, carol 서명 뒤 alice가 서명 차례 알림과 메일 할 일을 1건씩 받는다. bob은 없음")
    void signatureTurns() throws Exception {
        long id = startByBob();
        clearNotifications();

        signOk(BOB, id);
        assertTarget(only(CAROL, TURN), "HANDOVER", id);
        assertThat(mailJobs(carol)).isOne();

        signOk(CAROL, id);
        assertTarget(only(ALICE, TURN), "HANDOVER", id);
        assertThat(mailJobs(alice)).isOne();
        assertThat(notificationRows(bob, TURN)).isZero();
    }

    @Test
    @DisplayName("NTF-07a: bob → alice 인계에서 alice의 서명 차례 알림은 bob 서명 때 1건뿐(관리자 차례는 자기가 연 차례)")
    void ownerReceiverTurnOnlyOnce() throws Exception {
        readyDocument();
        long id = startOk(BOB, s, ALICE);
        signOk(BOB, id);
        assertThat(notificationRows(alice, TURN)).as("인계자 서명 뒤 인수자 차례").isOne();
        assertThat(mailJobs(alice)).isOne();

        signOk(ALICE, id);

        assertThat(notificationRows(alice, TURN)).isOne();
        assertThat(mailJobs(alice)).isOne();
    }

    @Test
    @DisplayName("NTF-07b: carol 서명의 본인 재확인이 실패하면 alice에게 서명 차례 알림·메일 할 일 없음")
    void failedSignatureRollsBack() throws Exception {
        long id = startByBob();
        signOk(BOB, id);
        clearNotifications();

        post(signatures(id), CAROL, body("\"reauth\":{\"password\":\"wrong-password-1\"}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("REAUTH_FAILED"));

        assertThat(notificationRows(alice)).isZero();
        assertThat(mailJobs(alice)).isZero();
    }

    @Test
    @DisplayName("NTF-08: 완료: bob HANDOVER_COMPLETED(대상 없음), carol 1건(이동 대상 인계, 캐럴님이 담당자), alice 없음")
    void handoverCompleted() throws Exception {
        long id = toAdminTurn();
        clearNotifications();

        signOk(ALICE, id);

        assertNoTarget(only(BOB, "HANDOVER_COMPLETED"));
        Map<String, Object> toCarol = only(CAROL, "HANDOVER_COMPLETED");
        assertTarget(toCarol, "HANDOVER", id);
        assertThat(message(toCarol)).contains("캐럴님이 담당자");
        assertThat(notificationRows(alice)).isZero();
    }

    @Test
    @DisplayName("NTF-09: carol 거부: bob·alice 취소(거부로, 이동 대상 인계), carol 없음")
    void rejectedByReceiver() throws Exception {
        long id = startByBob();
        signOk(BOB, id);
        clearNotifications();

        rejectOk(CAROL, id);

        for (String email : List.of(BOB, ALICE)) {
            Map<String, Object> n = only(email, CANCELLED);
            assertThat(message(n)).contains("거부로");
            assertTarget(n, "HANDOVER", id);
        }
        assertThat(notificationRows(carol)).isZero();
    }

    @Test
    @DisplayName("NTF-09a: ASSIGNOR_TURN에서 bob 거부: carol 대상 없음, alice 이동 대상 인계, bob 없음")
    void rejectedByAssignor() throws Exception {
        long id = startByBob();
        clearNotifications();

        rejectOk(BOB, id);

        assertNoTarget(only(CAROL, CANCELLED));
        assertTarget(only(ALICE, CANCELLED), "HANDOVER", id);
        assertThat(notificationRows(bob)).isZero();
    }

    @Test
    @DisplayName("NTF-09b: ADMIN_TURN에서 alice 거부: bob 이동 대상 인계, carol 대상 없음, alice 없음")
    void rejectedByOwner() throws Exception {
        long id = toAdminTurn();
        clearNotifications();

        rejectOk(ALICE, id);

        assertTarget(only(BOB, CANCELLED), "HANDOVER", id);
        assertNoTarget(only(CAROL, CANCELLED));
        assertThat(notificationRows(alice)).isZero();
    }

    @Test
    @DisplayName("NTF-09c: bob → alice 인계를 bob이 거부하면 alice는 1건, 이동 대상 인계(OWNER라 볼 수 있음)")
    void rejectedWithOwnerReceiver() throws Exception {
        readyDocument();
        long id = startOk(BOB, s, ALICE);
        clearNotifications();

        rejectOk(BOB, id);

        assertTarget(only(ALICE, CANCELLED), "HANDOVER", id);
    }

    @Test
    @DisplayName("NTF-09d: alice가 인계자인 인계를 carol이 거부하면 alice 1건(중복 없음), carol 없음")
    void rejectedWithOwnerAssignor() throws Exception {
        long s5 = createSpace(alice, g, "S5");
        assign(alice, s5, alice);
        readyDocument(ALICE, s5);
        long id = startOk(ALICE, s5, CAROL);
        signOk(ALICE, id);
        clearNotifications();

        rejectOk(CAROL, id);

        assertTarget(only(ALICE, CANCELLED), "HANDOVER", id);
        assertThat(notificationRows(carol)).isZero();
    }

    @Test
    @DisplayName("NTF-10: 만료 정리 작업: bob·carol·alice 취소(기한 만료로) 1건씩, carol만 대상 없음. 다시 실행해도 1건씩")
    void expiredByJob() throws Exception {
        long id = startByBob();
        signOk(BOB, id);
        passExpiry();
        clearNotifications();

        expiryJob.run();
        expiryJob.run();

        for (String email : List.of(BOB, CAROL, ALICE)) {
            assertThat(message(only(email, CANCELLED))).contains("기한 만료로");
        }
        assertNoTarget(only(CAROL, CANCELLED));
        assertTarget(only(BOB, CANCELLED), "HANDOVER", id);
        assertTarget(only(ALICE, CANCELLED), "HANDOVER", id);
    }

    @Test
    @DisplayName("NTF-10a: 기한이 지난 인계가 정리 전일 때 bob이 dave에게 다시 시작: 이전 인계 취소는 1건씩만, 새 인계 시작은 dave·alice")
    void expiredByRestart() throws Exception {
        long old = startByBob();
        signOk(BOB, old);
        passExpiry();
        clearNotifications();

        long next = startOk(BOB, s, DAVE);
        expiryJob.run();

        for (String email : List.of(BOB, CAROL, ALICE)) {
            assertThat(message(only(email, CANCELLED))).contains("기한 만료로");
        }
        assertTarget(only(DAVE, STARTED), "HANDOVER", next);
        assertTarget(only(ALICE, STARTED), "HANDOVER", next);
    }

    @Test
    @DisplayName("NTF-10b: 기한이 지난 인계의 인수자 carol이 탈퇴하면 bob·alice 취소 1건씩, carol의 알림 행 0건")
    void expiredByReceiverWithdrawal() throws Exception {
        long id = startByBob();
        passExpiry();
        clearNotifications();

        withdraw(CAROL).andExpect(status().is2xxSuccessful());

        assertThat(message(only(BOB, CANCELLED))).contains("기한 만료로");
        assertThat(message(only(ALICE, CANCELLED))).contains("기한 만료로");
        assertThat(notificationRows(carol)).isZero();
        assertThat(column(id, "cancel_reason")).isEqualTo("EXPIRED");
    }

    @Test
    @DisplayName("NTF-10c ①: 기한이 지난 인계의 인수자 carol이 G에서 이탈: bob·alice 취소 1건씩, carol은 취소 1건(일반 문구, 대상 없음)")
    void expiredByReceiverLeaving() throws Exception {
        startByBob();
        passExpiry();
        clearNotifications();

        leaveOk(CAROL, g);

        assertThat(message(only(BOB, CANCELLED))).contains("기한 만료로");
        assertThat(message(only(ALICE, CANCELLED))).contains("기한 만료로");
        assertThat(types(CAROL)).containsExactly(CANCELLED);
        assertMasked(only(CAROL, CANCELLED));
    }

    @Test
    @DisplayName("NTF-10c ②: 기한이 지난 인계의 인수자 carol을 멤버 제거: carol은 취소(일반 문구) + MEMBER_REMOVED(G 이름, 대상 없음)")
    void expiredByReceiverRemoval() throws Exception {
        startByBob();
        passExpiry();
        clearNotifications();

        removeMemberOk(g, carol);

        assertThat(message(only(BOB, CANCELLED))).contains("기한 만료로");
        assertThat(message(only(ALICE, CANCELLED))).contains("기한 만료로");
        assertThat(notificationRows(carol)).isEqualTo(2);
        assertMasked(only(CAROL, CANCELLED));
        Map<String, Object> removed = only(CAROL, "MEMBER_REMOVED");
        assertThat(message(removed)).contains("'G' 그룹");
        assertNoTarget(removed);
    }

    @Test
    @DisplayName("NTF-10d ①: 기한이 지난 인계가 있는 G를 삭제한 뒤 만료 정리 작업: EXPIRED로 정리되고 새 알림 0건")
    void expiryInArchivedGroupJob() throws Exception {
        long id = startByBob();
        passExpiry();
        deleteGroupOk(g, "G");
        clearNotifications();

        expiryJob.run();

        assertThat(column(id, "cancel_reason")).isEqualTo("EXPIRED");
        assertThat(allNotificationRows()).isZero();
    }

    @Test
    @DisplayName("NTF-10d ②: 기한이 지난 인계가 있는 G를 삭제한 뒤 carol 탈퇴(보관 중 그룹 이탈): 새 알림 0건")
    void expiryInArchivedGroupWithdrawal() throws Exception {
        long id = startByBob();
        passExpiry();
        deleteGroupOk(g, "G");
        clearNotifications();

        withdraw(CAROL).andExpect(status().is2xxSuccessful());

        assertThat(column(id, "cancel_reason")).isEqualTo("EXPIRED");
        assertThat(allNotificationRows()).isZero();
    }

    // --- 만료 임박 ---

    @Test
    @DisplayName("NTF-11: 기한 24시간+1초 전에는 0건, 정확히 24시간 전에 그때 차례인 bob에게 1건(기한 포함)과 메일 할 일, 다시 실행해도 1건")
    void expiryReminder() throws Exception {
        long id = startByBob();
        Instant expiresAt = expiresAt(id);
        clearNotifications();

        moveTo(expiresAt.minus(Duration.ofHours(24)).minusSeconds(1));
        reminderJob.run();
        assertThat(count("SELECT count(*) FROM notification WHERE type = ?", EXPIRING)).isZero();

        moveTo(expiresAt.minus(Duration.ofHours(24)));
        reminderJob.run();
        Map<String, Object> n = only(BOB, EXPIRING);
        assertThat(message(n)).contains(deadline(expiresAt));
        assertTarget(n, "HANDOVER", id);
        assertThat(mailJobs(bob)).isOne();
        assertThat(allNotificationRows()).as("그때 차례인 한 사람에게만").isOne();
        assertThat(allMailJobs()).isOne();

        reminderJob.run();
        assertThat(allNotificationRows()).isOne();
    }

    @Test
    @DisplayName("NTF-11a: 리마인더 뒤 bob이 서명하면 carol은 서명 차례 알림(메일 할 일 포함)만, 만료 임박은 0건")
    void expiryReminderOncePerHandover() throws Exception {
        long id = startByBob();
        moveTo(expiresAt(id).minus(Duration.ofHours(24)));
        reminderJob.run();
        clearNotifications();

        signOk(BOB, id);
        reminderJob.run();

        only(CAROL, TURN);
        assertThat(mailJobs(carol)).isOne();
        assertThat(notificationRows(carol, EXPIRING)).isZero();
    }

    @Test
    @DisplayName("NTF-11b: ADMIN_TURN에서 기한 23시간 전이면 그때의 OWNER alice가 만료 임박 1건")
    void expiryReminderToOwner() throws Exception {
        long id = toAdminTurn();
        moveTo(expiresAt(id).minus(Duration.ofHours(23)));
        clearNotifications();

        reminderJob.run();

        only(ALICE, EXPIRING);
        assertThat(allNotificationRows()).as("그때 차례인 한 사람에게만").isOne();
    }

    @Test
    @DisplayName("NTF-11c ①: 리마인더를 아직 보내지 않은 인계는 기한 1초 전에도 그때의 서명자에게 1건")
    void lateExpiryReminder() throws Exception {
        long id = startByBob();
        moveTo(expiresAt(id).minusSeconds(1));
        clearNotifications();

        reminderJob.run();

        only(BOB, EXPIRING);
        assertThat(allNotificationRows()).as("그때 차례인 한 사람에게만").isOne();
    }

    @Test
    @DisplayName("NTF-11c ②: 기한 정각에는 리마인더 0건(만료 정리가 맡는다)")
    void noExpiryReminderAtDeadline() throws Exception {
        long id = startByBob();
        moveTo(expiresAt(id));
        clearNotifications();

        reminderJob.run();

        assertThat(allNotificationRows()).isZero();
    }

    @Test
    @DisplayName("NTF-11d: 기한 23시간 전이어도 거부로 취소된 인계 / 그룹이 삭제된 인계에는 리마인더 0건")
    void noExpiryReminderForEndedOrArchived() throws Exception {
        long cancelled = startByBob();
        rejectOk(BOB, cancelled);
        long g2 = createGroup(alice, "G2");
        join(g2, alice, carol);
        long s9 = createSpace(alice, g2, "S9");
        assign(alice, s9, alice);
        readyDocument(ALICE, s9);
        long archived = startOk(ALICE, s9, CAROL);
        // 진행 중 인계가 있으면 API로 그룹을 지울 수 없으므로 삭제 상태를 바로 만든다 (경계 케이스).
        // 취소된 인계는 살아 있는 G에, 진행 중 인계는 삭제된 G2에 두어 두 조건을 따로 확인한다
        jdbcTemplate.update("UPDATE groups SET deleted_at = ? WHERE id = ?", Timestamp.from(clock.instant()), g2);
        moveTo(expiresAt(archived).minus(Duration.ofHours(23)));
        clearNotifications();

        reminderJob.run();

        assertThat(allNotificationRows()).isZero();
    }

    @Test
    @DisplayName("NTF-11e: 후보 두 건 중 첫 건 처리에서 예외가 나도 둘째 건은 1건 발행, 첫 건은 다음 실행에서 다시 시도")
    void expiryReminderContinuesAfterFailure() throws Exception {
        long failing = startByBob();
        long other = startInS2();
        long third = startInNewSpace("S3", "grace@example.com", "그레이스", "henry@example.com", "헨리");
        moveTo(expiresAt(third).minus(Duration.ofHours(23)));
        clearNotifications();

        withFailingUpdate("handover", "OLD.id = " + failing, () -> assertThat(reminderJob.run()).isEqualTo(2));

        only(ERIN, EXPIRING);
        only("grace@example.com", EXPIRING);
        assertThat(other).isPositive();
        assertThat(notificationRows(bob, EXPIRING)).isZero();
        assertThat(instantColumn(failing, "expiry_reminded_at")).isNull();

        reminderJob.run();
        only(BOB, EXPIRING);
    }

    @Test
    @DisplayName("NTF-11f: ADMIN_TURN에서 리마인더와 OWNER 양도가 동시에 오면 받는 사람은 커밋 순서에 맞는 한 명")
    void expiryReminderRacesOwnerTransfer() throws Exception {
        long id = toAdminTurn();
        moveTo(expiresAt(id).minus(Duration.ofHours(23)));
        clearNotifications();

        List<Outcome> outcomes = race(() -> reminderJob.run(), () -> as(alice, () -> groupService.transferOwner(alice,
                g, new GroupDto.TransferReq(dave, new AuthDto.ReauthReq(PASSWORD, null)))));
        assertThat(outcomes).allMatch(Outcome::succeeded);

        List<Map<String, Object>> reminders = jdbcTemplate.queryForList(
                "SELECT id, recipient_id FROM notification WHERE type = ?", EXPIRING);
        assertThat(reminders).as("만료 임박은 한 번만").hasSize(1);
        long reminderId = ((Number) reminders.getFirst().get("id")).longValue();
        long recipient = ((Number) reminders.getFirst().get("recipient_id")).longValue();
        long transferTurnId = jdbcTemplate.queryForObject(
                "SELECT id FROM notification WHERE type = ? AND recipient_id = ?", Long.class, TURN, dave);
        // 두 작업은 그룹 행 잠금으로 줄을 서므로 알림 id 순서가 커밋 순서다
        if (recipient == alice) {
            assertThat(reminderId).as("리마인더가 먼저 커밋되었을 때만 이전 OWNER가 받는다").isLessThan(transferTurnId);
        } else {
            assertThat(recipient).isEqualTo(dave);
            assertThat(reminderId).as("양도가 먼저면 새 OWNER가 받는다").isGreaterThan(transferTurnId);
        }
    }

    // --- 알리지 않는 일 ---

    @Test
    @DisplayName("NTF-12: 담당자 혼자 관리하는 행위(업로드, 폴더, 휴지통 이동·복구, 인수인계서 저장, 챗봇 질문)는 알림 0건")
    void ownWorkIsNotNotified() throws Exception {
        long item = uploadOne(null, "a.txt", "자료 내용");
        folder(null, "폴더");
        trash(item);
        restore(item);
        saveOk(blankDocument());
        askOk("이 자료는 무엇인가요?");

        assertThat(allNotificationRows()).isZero();
    }

    // --- 초대 응답·멤버 ---

    @Test
    @DisplayName("NTF-13 ①: erin이 수락하면 alice INVITATION_ACCEPTED(에린, 이동 대상 G), erin 없음")
    void invitationAccepted() throws Exception {
        long erin = createUser(ERIN, "에린", null);
        long invitation = invite(ALICE, g, ERIN);
        clearNotifications();

        post("/api/v1/invitations/" + invitation + "/accept", ERIN, null).andExpect(status().is2xxSuccessful());

        Map<String, Object> n = only(ALICE, "INVITATION_ACCEPTED");
        assertThat(message(n)).contains("에린");
        assertTarget(n, "GROUP", g);
        assertThat(notificationRows(erin)).isZero();
    }

    @Test
    @DisplayName("NTF-13 ②: erin이 거절하면 alice INVITATION_DECLINED(초대한 이메일, 이름 아님, 이동 대상 G), erin 없음")
    void invitationDeclined() throws Exception {
        long erin = createUser(ERIN, "에린", null);
        long invitation = invite(ALICE, g, ERIN);
        clearNotifications();

        post("/api/v1/invitations/" + invitation + "/decline", ERIN, null).andExpect(status().isNoContent());

        Map<String, Object> n = only(ALICE, "INVITATION_DECLINED");
        assertThat(message(n)).contains(ERIN).doesNotContain("에린");
        assertTarget(n, "GROUP", g);
        assertThat(notificationRows(erin)).isZero();
    }

    @Test
    @DisplayName("NTF-13a ①: 초대 뒤 OWNER가 dave로 바뀌면 수락 알림은 dave가 받는다")
    void invitationAcceptedAfterTransfer() throws Exception {
        createUser(ERIN, "에린", null);
        long invitation = invite(ALICE, g, ERIN);
        transferOk(dave);
        clearNotifications();

        post("/api/v1/invitations/" + invitation + "/accept", ERIN, null).andExpect(status().is2xxSuccessful());

        only(DAVE, "INVITATION_ACCEPTED");
        assertThat(notificationRows(alice)).isZero();
    }

    @Test
    @DisplayName("NTF-13a ②: 초대 뒤 OWNER가 dave로 바뀌면 거절 알림은 dave가 받는다")
    void invitationDeclinedAfterTransfer() throws Exception {
        createUser(ERIN, "에린", null);
        long invitation = invite(ALICE, g, ERIN);
        transferOk(dave);
        clearNotifications();

        post("/api/v1/invitations/" + invitation + "/decline", ERIN, null).andExpect(status().isNoContent());

        only(DAVE, "INVITATION_DECLINED");
        assertThat(notificationRows(alice)).isZero();
    }

    @Test
    @DisplayName("NTF-14: 멤버 제거면 dave MEMBER_REMOVED(G 이름, 대상 없음), alice 없음")
    void memberRemoved() throws Exception {
        removeMemberOk(g, dave);

        Map<String, Object> n = only(DAVE, "MEMBER_REMOVED");
        assertThat(message(n)).contains("'G' 그룹");
        assertNoTarget(n);
        assertThat(notificationRows(alice)).isZero();
    }

    @Test
    @DisplayName("NTF-14: 스스로 이탈하면 그때의 OWNER alice에게 MEMBER_LEFT 1건(dave 이름과 G 이름, 이동 대상 G), 다른 사람은 없음")
    void memberLeftNotifiesOwner() throws Exception {
        leaveOk(DAVE, g);

        Map<String, Object> n = only(ALICE, MEMBER_LEFT);
        assertThat(message(n)).contains("데이브님이").contains("'G' 그룹");
        assertTarget(n, "GROUP", g);
        assertThat(allNotificationRows()).isOne();
    }

    @Test
    @DisplayName("NTF-13b ①: alice가 그룹을 잠그고 초대를 취소하는 동안 erin이 거절하면 409, 초대는 CANCELED, 거절 알림 0건")
    void declineRacingCancellation() throws Exception {
        long invitation = invitationRacingCancellation("decline");

        assertThat(notificationRows(alice, "INVITATION_DECLINED")).isZero();
        assertThat(invitationStatus(invitation)).isEqualTo("CANCELED");
    }

    @Test
    @DisplayName("NTF-13b ②: alice가 그룹을 잠그고 초대를 취소하는 동안 erin이 수락하면 409, 초대는 CANCELED, erin은 멤버 아님, 수락 알림 0건")
    void acceptRacingCancellation() throws Exception {
        long invitation = invitationRacingCancellation("accept");

        assertThat(notificationRows(alice, "INVITATION_ACCEPTED")).isZero();
        assertThat(invitationStatus(invitation)).isEqualTo("CANCELED");
        assertThat(count("SELECT count(*) FROM group_member WHERE group_id = ? AND user_id = ?", g, erin())).isZero();
    }

    @Test
    @DisplayName("NTF-14b: 멤버 carol이 탈퇴해 그룹을 떠나면 alice에게 MEMBER_LEFT 1건, 문구에 '캐럴 (탈퇴)님이'")
    void withdrawalIsLeaving() throws Exception {
        withdraw(CAROL).andExpect(status().is2xxSuccessful());

        Map<String, Object> n = only(ALICE, MEMBER_LEFT);
        assertThat(message(n)).contains("캐럴 (탈퇴)님이").contains("'G' 그룹");
        assertTarget(n, "GROUP", g);
    }

    @Test
    @DisplayName("NTF-14a ①: 제거된 dave의 알림은 바뀐 G 이름을 보여 주고, 다른 사람 이름은 없다")
    void memberRemovedShowsCurrentGroupName() throws Exception {
        removeMemberOk(g, dave);

        renameGroup(g, "NewG");

        Map<String, Object> n = only(DAVE, "MEMBER_REMOVED");
        assertThat(message(n)).contains("'NewG' 그룹").doesNotContain("앨리스");
    }

    @Test
    @DisplayName("NTF-14a ②: 제거된 dave의 알림은 G가 삭제되면 일반 문구")
    void memberRemovedMaskedAfterGroupDeletion() throws Exception {
        removeMemberOk(g, dave);

        deleteGroupOk(g, "G");

        assertMasked(only(DAVE, "MEMBER_REMOVED"));
    }

    // --- 삭제 요청 응답 ---

    @Test
    @DisplayName("NTF-15 ①: bob이 승인하면 alice SPACE_DELETION_APPROVED(G 이름만, S 이름은 응답 어디에도 없음, 대상 없음), bob 없음")
    void deletionApproved() throws Exception {
        renameSpace(s, "회계자료");
        requestDeletionOk(ALICE, s);
        clearNotifications();

        approveDeletion(BOB, s).andExpect(status().isNoContent());

        Map<String, Object> n = only(ALICE, "SPACE_DELETION_APPROVED");
        assertThat(message(n)).contains("'G' 그룹");
        assertNoTarget(n);
        assertThat(notificationsBody(ALICE)).doesNotContain("회계자료");
        assertThat(notificationRows(bob)).isZero();
    }

    @Test
    @DisplayName("NTF-15 ②: bob이 거절하면 alice SPACE_DELETION_REJECTED(밥님이, S 이름, 이동 대상 S), bob 없음")
    void deletionRejected() throws Exception {
        renameSpace(s, "회계자료");
        requestDeletionOk(ALICE, s);
        clearNotifications();

        rejectDeletion(BOB, s).andExpect(status().isNoContent());

        Map<String, Object> n = only(ALICE, "SPACE_DELETION_REJECTED");
        assertThat(message(n)).contains("밥님이").contains("'회계자료'");
        assertTarget(n, "SPACE", s);
        assertThat(notificationRows(bob)).isZero();
    }

    @Test
    @DisplayName("NTF-15a: bob 요청을 alice가 승인하면 bob APPROVED 1건(S 이름 없음, 스페이스가 삭제되어도 일반 문구가 아님)")
    void deletionApprovedToAssignee() throws Exception {
        approvedRequestOfBob();

        Map<String, Object> n = only(BOB, "SPACE_DELETION_APPROVED");
        assertThat(message(n)).isNotEqualTo(MASKED).contains("'G' 그룹");
        assertNoTarget(n);
        assertThat(notificationsBody(BOB)).doesNotContain("회계자료");
        assertThat(notificationRows(alice)).as("승인한 사람").isZero();
    }

    @Test
    @DisplayName("NTF-15b ①: NTF-15a 뒤 bob이 G에서 이탈하면 일반 문구, 대상 없음")
    void deletionApprovedMaskedAfterLeaving() throws Exception {
        approvedRequestOfBob();

        leaveOk(BOB, g);

        assertMasked(only(BOB, "SPACE_DELETION_APPROVED"));
    }

    @Test
    @DisplayName("NTF-15b ②: NTF-15a 뒤 G가 삭제되면 일반 문구, 대상 없음")
    void deletionApprovedMaskedAfterGroupDeletion() throws Exception {
        approvedRequestOfBob();

        deleteGroupOk(g, "G");

        assertMasked(only(BOB, "SPACE_DELETION_APPROVED"));
    }

    @Test
    @DisplayName("NTF-15b ③: S의 보관 기간이 끝나 영구 삭제되면 그 알림 행도 삭제된다")
    void deletionApprovedPurgedWithSpace() throws Exception {
        approvedRequestOfBob();
        assertThat(notificationRows(bob, "SPACE_DELETION_APPROVED")).as("전제: 승인 알림이 있다").isOne();

        clock.advance(RETENTION);
        purgeService.purgeExpired();

        assertThat(notificationRows(bob, "SPACE_DELETION_APPROVED")).isZero();
        assertThat(count("SELECT count(*) FROM space WHERE id = ?", s)).isZero();
    }

    // --- 그룹 삭제·초대 취소·삭제 요청 철회 ---

    @Test
    @DisplayName("NTF-17: G를 삭제하면 bob·carol·dave에게 GROUP_DELETED(G 이름, 대상 없음). alice 없음, 대기 중 초대의 erin과 무효가 된 삭제 요청에는 알림 없음")
    void groupDeleted() throws Exception {
        long erin = createUser(ERIN, "에린", null);
        invite(ALICE, g, ERIN);
        requestDeletionOk(ALICE, s);
        clearNotifications();

        deleteGroupOk(g, "G");

        for (String email : List.of(BOB, CAROL, DAVE)) {
            Map<String, Object> n = only(email, GROUP_DELETED);
            assertThat(message(n)).contains("'G' 그룹");
            assertNoTarget(n);
        }
        assertThat(notificationRows(alice)).isZero();
        assertThat(notificationRows(erin)).isZero();
        assertThat(allNotificationRows()).as("멤버 세 사람의 그룹 삭제 알림뿐").isEqualTo(3);
    }

    @Test
    @DisplayName("NTF-17a ①: 그룹 삭제 알림은 G가 삭제되어도 G 이름을 보여 주고, bob의 다른 G 알림은 일반 문구")
    void groupDeletedShowsGroupName() throws Exception {
        insertNotification(bob, "OWNER_TRANSFERRED", alice, g, null, null, null, "GROUP", clock.instant());

        deleteGroupOk(g, "G");

        assertThat(message(only(BOB, GROUP_DELETED))).contains("'G' 그룹");
        assertMasked(only(BOB, "OWNER_TRANSFERRED"));
    }

    @Test
    @DisplayName("NTF-17a ②: G의 보관 기간이 끝나 영구 삭제되면 그룹 삭제 알림 행도 삭제된다")
    void groupDeletedPurgedWithGroup() throws Exception {
        deleteGroupOk(g, "G");
        assertThat(notificationRows(bob, GROUP_DELETED)).as("전제: 그룹 삭제 알림이 있다").isOne();

        clock.advance(RETENTION);
        purgeService.purgeExpired();

        assertThat(count("SELECT count(*) FROM notification WHERE type = ?", GROUP_DELETED)).isZero();
    }

    @Test
    @DisplayName("NTF-18: erin 초대를 alice가 취소하면 erin에게 INVITATION_CANCELLED(G 이름, 대상 없음). alice 없음")
    void invitationCancelled() throws Exception {
        createUser(ERIN, "에린", null);
        long invitation = invite(ALICE, g, ERIN);

        cancelInvitation(g, invitation);

        Map<String, Object> n = only(ERIN, INVITATION_CANCELLED);
        assertThat(message(n)).contains("'G' 그룹");
        assertNoTarget(n);
        assertMasked(only(ERIN, INVITED));
        assertThat(notificationRows(alice)).isZero();
    }

    @Test
    @DisplayName("NTF-18a: 가입하지 않은 이메일 / 인증 대기 계정의 초대 취소, 다시 초대로 무효가 된 초대는 INVITATION_CANCELLED 0건")
    void invitationCancelledWithoutNotification() throws Exception {
        userRepository.saveAndFlush(User.pending(User.normalizeEmail("pending@example.com"),
                passwordEncoder.encode(PASSWORD), "대기", null));
        cancelInvitation(g, invite(ALICE, g, "nobody@example.com"));
        cancelInvitation(g, invite(ALICE, g, "pending@example.com"));
        assertThat(allNotificationRows()).isZero();

        createUser(ERIN, "에린", null);
        invite(ALICE, g, ERIN);
        invite(ALICE, g, ERIN);

        assertThat(types(ERIN)).containsExactly(INVITED, INVITED);
    }

    @Test
    @DisplayName("NTF-18b: 초대 취소 알림은 바뀐 G 이름을 보여 주고, G가 삭제되면 일반 문구")
    void invitationCancelledFollowsGroup() throws Exception {
        createUser(ERIN, "에린", null);
        cancelInvitation(g, invite(ALICE, g, ERIN));

        renameGroup(g, "NewG");
        assertThat(message(only(ERIN, INVITATION_CANCELLED))).contains("'NewG' 그룹");

        deleteGroupOk(g, "NewG");
        assertMasked(only(ERIN, INVITATION_CANCELLED));
    }

    @Test
    @DisplayName("NTF-19: 삭제 요청을 철회하면 상대에게 SPACE_DELETION_WITHDRAWN(요청한 사람 이름과 S 이름, 이동 대상 S). 철회한 사람은 없음")
    void deletionWithdrawn() throws Exception {
        requestDeletionOk(ALICE, s);
        withdrawDeletion(ALICE, s);

        Map<String, Object> toBob = only(BOB, DELETION_WITHDRAWN);
        assertThat(message(toBob)).contains("앨리스님이").contains("'S' 스페이스");
        assertTarget(toBob, "SPACE", s);
        assertThat(notificationRows(alice)).isZero();

        requestDeletionOk(BOB, s);
        withdrawDeletion(BOB, s);

        Map<String, Object> toAlice = only(ALICE, DELETION_WITHDRAWN);
        assertThat(message(toAlice)).contains("밥님이");
        assertThat(notificationRows(bob, DELETION_WITHDRAWN)).as("①의 1건만").isOne();
    }

    @Test
    @DisplayName("NTF-17a ③: G가 복구된 뒤 dave가 이탈하고 G 이름이 바뀌면 dave의 그룹 삭제 알림은 일반 문구")
    void groupDeletedMaskedAfterRestoreAndLeaving() throws Exception {
        deleteGroupOk(g, "G");
        // 복구(S8-b)를 흉내 낸다
        jdbcTemplate.update("UPDATE groups SET deleted_at = NULL WHERE id = ?", g);
        leaveOk(DAVE, g);
        renameGroup(g, "NewG");

        Map<String, Object> n = only(DAVE, GROUP_DELETED);
        assertMasked(n);
        assertThat(notificationsBody(DAVE)).doesNotContain("NewG");
    }

    /**
     * alice가 초대 취소 트랜잭션(그룹 행 잠금)을 쥔 채 멈춘 사이 erin이 응답을 보내 그룹 잠금을 기다리게 하고, alice를 커밋한다.
     * erin의 응답은 409 INVITATION_NOT_PENDING이어야 한다. 초대 id
     */
    private long invitationRacingCancellation(String action) throws Exception {
        createUser(ERIN, "에린", null);
        long invitation = invite(ALICE, g, ERIN);
        session(ERIN);
        CountDownLatch locked = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            Future<?> owner = executor.submit(() -> transactionTemplate.executeWithoutResult(status -> {
                invitationService.cancel(alice, g, invitation);
                locked.countDown();
                try {
                    release.await(10, TimeUnit.SECONDS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }));
            assertThat(locked.await(10, TimeUnit.SECONDS)).isTrue();
            Future<MvcResult> response = executor.submit(
                    () -> post("/api/v1/invitations/" + invitation + "/" + action, ERIN, null).andReturn());
            awaitLockWait();
            release.countDown();
            owner.get(10, TimeUnit.SECONDS);
            MvcResult result = response.get(10, TimeUnit.SECONDS);

            assertThat(result.getResponse().getStatus()).isEqualTo(409);
            assertThat(result.getResponse().getContentAsString()).contains("INVITATION_NOT_PENDING");
        } finally {
            release.countDown();
            executor.shutdownNow();
        }
        return invitation;
    }

    /** 다른 연결이 행 잠금을 기다리기 시작할 때까지 기다린다 */
    private void awaitLockWait() throws InterruptedException {
        for (int i = 0; i < 200; i++) {
            Long waiting = count("SELECT count(*) FROM pg_stat_activity WHERE wait_event_type = 'Lock'");
            if (waiting != null && waiting > 0) {
                return;
            }
            Thread.sleep(50);
        }
        throw new AssertionError("잠금 대기가 생기지 않았다");
    }

    private String invitationStatus(long invitationId) {
        return jdbcTemplate.queryForObject("SELECT status FROM invitation WHERE id = ?", String.class, invitationId);
    }

    private long erin() {
        return jdbcTemplate.queryForObject("SELECT id FROM users WHERE email = ?", Long.class, ERIN);
    }

    private void cancelInvitation(long groupId, long invitationId) throws Exception {
        delete("/api/v1/groups/" + groupId + "/invitations/" + invitationId, ALICE).andExpect(status().isNoContent());
    }

    private void withdrawDeletion(String email, long spaceId) throws Exception {
        delete("/api/v1/spaces/" + spaceId + "/deletion-request", email).andExpect(status().isNoContent());
    }

    private void createOperator(String email) {
        long id = createUser(email, "운영", null);
        jdbcTemplate.update("UPDATE users SET role = 'OPERATOR' WHERE id = ?", id);
    }

    private void approvedRequestOfBob() throws Exception {
        renameSpace(s, "회계자료");
        requestDeletionOk(BOB, s);
        approveDeletion(ALICE, s).andExpect(status().isNoContent());
        jdbcTemplate.update("DELETE FROM notification WHERE type <> 'SPACE_DELETION_APPROVED'");
    }

    // --- 삭제 요청 만료 ---

    @Test
    @DisplayName("NTF-16: 삭제 요청 만료 작업: 기한 1초 전 0건, 기한에 alice·bob 1건씩(이동 대상 S), 다시 실행해도 1건씩")
    void deletionExpiredByJob() throws Exception {
        requestDeletionOk(ALICE, s);
        Instant expiresAt = pendingRequestExpiry(s);
        clearNotifications();

        moveTo(expiresAt.minusSeconds(1));
        deletionExpiryJob.run();
        assertThat(allNotificationRows()).isZero();

        moveTo(expiresAt);
        deletionExpiryJob.run();
        deletionExpiryJob.run();
        assertTarget(only(ALICE, DELETION_EXPIRED), "SPACE", s);
        assertTarget(only(BOB, DELETION_EXPIRED), "SPACE", s);
    }

    @Test
    @DisplayName("NTF-16a: 기한이 지난 요청이 작업 전일 때 bob이 새로 요청하면 옛 요청 만료는 1건씩만, 새 요청 알림은 alice에게")
    void deletionExpiredByNewRequest() throws Exception {
        requestDeletionOk(ALICE, s);
        moveTo(pendingRequestExpiry(s));
        clearNotifications();

        requestDeletionOk(BOB, s);
        deletionExpiryJob.run();

        only(ALICE, DELETION_EXPIRED);
        only(BOB, DELETION_EXPIRED);
        only(ALICE, "SPACE_DELETION_REQUESTED");
    }

    @Test
    @DisplayName("NTF-16a2: bob(담당자)의 요청이 만료되면 bob과 그때의 OWNER alice가 1건씩")
    void deletionRequestOfAssigneeExpired() throws Exception {
        requestDeletionOk(BOB, s);
        moveTo(pendingRequestExpiry(s));
        clearNotifications();

        deletionExpiryJob.run();

        only(BOB, DELETION_EXPIRED);
        only(ALICE, DELETION_EXPIRED);
    }

    @Test
    @DisplayName("NTF-16a3: 기한이 지난 요청을 bob이 승인하면 409(롤백, 알림 0건, 요청 PENDING), 만료 작업 뒤 alice·bob 1건씩")
    void approvingExpiredRequestRollsBack() throws Exception {
        requestDeletionOk(ALICE, s);
        moveTo(pendingRequestExpiry(s));
        clearNotifications();

        approveDeletion(BOB, s).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DELETION_REQUEST_NOT_PENDING"));
        assertThat(allNotificationRows()).isZero();
        assertThat(requestStatus(s)).isEqualTo("PENDING");

        deletionExpiryJob.run();
        only(ALICE, DELETION_EXPIRED);
        only(BOB, DELETION_EXPIRED);
    }

    @Test
    @DisplayName("NTF-16b: 기한이 지난 요청을 조회(읽기 경로)하면 404, 알림 0건, 요청은 PENDING 그대로")
    void readingExpiredRequestWritesNothing() throws Exception {
        requestDeletionOk(ALICE, s);
        moveTo(pendingRequestExpiry(s));
        clearNotifications();

        get("/api/v1/spaces/" + s + "/deletion-request", ALICE).andExpect(status().isNotFound());

        assertThat(allNotificationRows()).isZero();
        assertThat(requestStatus(s)).isEqualTo("PENDING");
    }

    @Test
    @DisplayName("NTF-16d: 기한이 지난 요청 두 건 중 첫 건 처리에서 예외가 나도 둘째 건은 만료·알림, 첫 건은 다음 실행에서 다시 시도")
    void deletionExpiryContinuesAfterFailure() throws Exception {
        assign(alice, s2, dave);
        long s3 = createSpace(alice, g, "S3");
        assign(alice, s3, carol);
        requestDeletionOk(ALICE, s2);
        requestDeletionOk(ALICE, s);
        requestDeletionOk(ALICE, s3);
        moveTo(pendingRequestExpiry(s3));
        clearNotifications();

        withFailingUpdate("space_deletion_request", "OLD.space_id = " + s,
                () -> assertThat(deletionExpiryJob.run()).isEqualTo(2));

        only(DAVE, DELETION_EXPIRED);
        only(CAROL, DELETION_EXPIRED);
        assertThat(notificationRows(bob)).isZero();
        assertThat(requestStatus(s)).isEqualTo("PENDING");

        deletionExpiryJob.run();
        only(BOB, DELETION_EXPIRED);
    }

    @Test
    @DisplayName("NTF-16c: 인계 시작·긴급 재지정·OWNER 양도로 무효가 된 요청은 만료 알림 0건")
    void invalidatedRequestIsNotExpired() throws Exception {
        assign(alice, s2, dave);
        long s3 = createSpace(alice, g, "S3");
        assign(alice, s3, carol);
        requestDeletionOk(ALICE, s);
        requestDeletionOk(ALICE, s2);
        requestDeletionOk(ALICE, s3);
        Instant expiresAt = pendingRequestExpiry(s);
        startByBob();
        forceReassign(s2, alice);
        transferOk(dave);
        moveTo(expiresAt);
        clearNotifications();

        deletionExpiryJob.run();

        assertThat(count("SELECT count(*) FROM notification WHERE type = ?", DELETION_EXPIRED)).isZero();
    }

    /** 새 멤버 두 명을 만들어 새 스페이스에서 담당자 → 인수자 인계를 시작한다. 인계 id */
    private long startInNewSpace(String spaceName, String assignorEmail, String assignorName, String receiverEmail,
            String receiverName) throws Exception {
        long assignor = newMember(assignorEmail, assignorName);
        newMember(receiverEmail, receiverName);
        long space = createSpace(alice, g, spaceName);
        assign(alice, space, assignor);
        readyDocument(assignorEmail, space);
        return startOk(assignorEmail, space, receiverEmail);
    }

    private Instant pendingRequestExpiry(long spaceId) {
        return jdbcTemplate.queryForObject(
                "SELECT expires_at FROM space_deletion_request WHERE space_id = ? AND status = 'PENDING'",
                Timestamp.class, spaceId).toInstant();
    }

    private String requestStatus(long spaceId) {
        return jdbcTemplate.queryForObject(
                "SELECT status FROM space_deletion_request WHERE space_id = ? ORDER BY id DESC LIMIT 1",
                String.class, spaceId);
    }
}
