package com.back.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doThrow;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.back.notification.application.NotificationRecipients;
import com.back.support.NotificationTestSupport;
import jakarta.mail.internet.MimeMessage;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mail.MailSendException;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

/**
 * 알림 메일: 아웃박스, 보내기 직전 확인, 재시도 (정책 11.3, DESIGN_REVIEW.md 6.17, TEST_SPEC 11.3).
 * 처리기는 테스트 설정에서 끄고 {@link #drainMail()}로 직접 돌린다.
 */
class NotificationMailTest extends NotificationTestSupport {

    private static final String FRONTEND = "http://localhost:3000";
    private static final String OPT_OUT = "알림 메일을 받고 싶지 않으면 인계점 프로필의 알림 설정에서 끌 수 있습니다: "
            + FRONTEND + "/profile";

    /** 발송 직전 확인에서 예외를 내기 위한 감시 대역 (NTF-34a ①). 스텁이 없으면 실제 판정을 그대로 쓴다 */
    @MockitoSpyBean
    NotificationRecipients recipients;

    /** bob이 서명해 carol에게 서명 차례 메일 할 일 1건을 만든다. 받은 메일함은 비운다. 인계 id */
    private long carolTurnJob() throws Exception {
        long id = startByBob();
        signOk(BOB, id);
        assertThat(mailJobs(carol)).isOne();
        greenMail.purgeEmailFromAllMailboxes();
        return id;
    }

    private Map<String, Object> onlyJob() {
        return jdbcTemplate.queryForMap("SELECT * FROM notification_mail");
    }

    private static Instant instant(Map<String, Object> row, String column) {
        return ((Timestamp) row.get(column)).toInstant();
    }

    // --- 보내기 ---

    @Test
    @DisplayName("NTF-30: 서명 차례 메일: 제목, 본문(스페이스·그룹 이름, 한국 시간 기한, 인계 링크, 끄는 안내), 보낸 뒤 할 일 0건, 알림은 남음")
    void signatureTurnMail() throws Exception {
        renameSpace(s, "회계자료");
        renameGroup(g, "TeamAlpha");
        long id = carolTurnJob();
        Instant expiresAt = expiresAt(id);

        drainMail();

        List<MimeMessage> mails = mailsTo(CAROL);
        assertThat(mails).hasSize(1);
        assertThat(mails.getFirst().getSubject()).isEqualTo("[인계점] 서명할 차례입니다: 회계자료");
        String body = mailBody(mails.getFirst());
        assertThat(body).contains("회계자료", "TeamAlpha", deadline(expiresAt), FRONTEND + "/handovers/" + id, OPT_OUT);
        assertThat(body.indexOf(OPT_OUT)).as("끄는 안내는 본문 끝에").isGreaterThan(body.indexOf("/handovers/"));
        assertThat(allMailJobs()).isZero();
        assertThat(notificationRows(carol, "SIGNATURE_TURN")).isOne();
    }

    @Test
    @DisplayName("NTF-30a: 만료 임박 메일: 제목 '[인계점] 인계 기한이 다가옵니다: {스페이스}', 본문에 기한과 끄는 안내")
    void expiringMail() throws Exception {
        renameSpace(s, "회계자료");
        long id = startByBob();
        Instant expiresAt = expiresAt(id);
        moveTo(expiresAt.minus(Duration.ofHours(23)));
        reminderJob.run();
        greenMail.purgeEmailFromAllMailboxes();

        drainMail();

        List<MimeMessage> mails = mailsTo(BOB);
        assertThat(mails).hasSize(1);
        assertThat(mails.getFirst().getSubject()).isEqualTo("[인계점] 인계 기한이 다가옵니다: 회계자료");
        assertThat(mailBody(mails.getFirst())).contains(deadline(expiresAt), OPT_OUT);
    }

    // --- 설정과 보내기 직전 확인 ---

    @Test
    @DisplayName("NTF-31: carol의 알림 메일이 꺼져 있으면 알림 1건, 메일 할 일 0건, 메일 0통")
    void mailOff() throws Exception {
        setMailEnabled(carol, false);
        long id = startByBob();

        signOk(BOB, id);
        drainMail();

        assertThat(notificationRows(carol, "SIGNATURE_TURN")).isOne();
        assertThat(mailJobs(carol)).isZero();
        assertThat(mailsTo(CAROL)).isEmpty();
    }

    @Test
    @DisplayName("NTF-31a: 할 일이 생긴 뒤 carol이 메일을 끄면 보내지 않고 할 일을 지운다")
    void mailTurnedOffBeforeSending() throws Exception {
        carolTurnJob();
        setMailEnabled(carol, false);

        drainMail();

        assertThat(mailsTo(CAROL)).isEmpty();
        assertThat(allMailJobs()).isZero();
    }

    @Test
    @DisplayName("NTF-32 ①: 보내기 전에 carol이 서명하면 carol에게 0통(할 일 삭제), alice의 관리자 차례 메일은 1통")
    void turnPassedBySigning() throws Exception {
        long id = carolTurnJob();
        signOk(CAROL, id);

        drainMail();

        assertThat(mailsTo(CAROL)).isEmpty();
        assertThat(mailJobs(carol)).isZero();
        assertThat(mailsTo(ALICE)).hasSize(1);
    }

    @Test
    @DisplayName("NTF-32 ②: 보내기 전에 carol이 거부하면 0통, 할 일 0건")
    void turnPassedByRejecting() throws Exception {
        long id = carolTurnJob();
        rejectOk(CAROL, id);

        drainMail();

        assertThat(mailsTo(CAROL)).isEmpty();
        assertThat(mailJobs(carol)).isZero();
    }

    @Test
    @DisplayName("NTF-32 ③: 보내기 전에 기한이 지나면(정리 전) 0통, 할 일 0건")
    void turnPassedByExpiry() throws Exception {
        carolTurnJob();
        passExpiry();

        drainMail();

        assertThat(mailsTo(CAROL)).isEmpty();
        assertThat(mailJobs(carol)).isZero();
    }

    @Test
    @DisplayName("NTF-32 ④: 보내기 전에 dave로 긴급 재지정되면 0통, 할 일 0건")
    void turnPassedByForcedReassignment() throws Exception {
        carolTurnJob();
        forceReassignTo(dave);

        drainMail();

        assertThat(mailsTo(CAROL)).isEmpty();
        assertThat(mailJobs(carol)).isZero();
    }

    @Test
    @DisplayName("NTF-32a: 관리자 차례 메일을 보내기 전에 alice가 dave에게 양도하면 alice 0통, dave에게 양도로 생긴 메일 1통")
    void turnPassedByOwnerTransfer() throws Exception {
        toAdminTurn();
        assertThat(mailJobs(alice)).isOne();
        transferOk(dave);
        greenMail.purgeEmailFromAllMailboxes();

        drainMail();

        assertThat(mailsTo(ALICE)).isEmpty();
        assertThat(mailsTo(DAVE)).hasSize(1);
        assertThat(allMailJobs()).isZero();
    }

    @Test
    @DisplayName("NTF-32b: 메일 할 일이 남았는데 그 그룹이 삭제 상태면 0통, 할 일 0건(정책 11.3 제5항)")
    void targetDeletedBeforeSending() throws Exception {
        carolTurnJob();
        // 진행 중 인계가 있으면 API로 그룹을 지울 수 없으므로 삭제 상태를 바로 만든다 (경계 케이스)
        jdbcTemplate.update("UPDATE groups SET deleted_at = ? WHERE id = ?", Timestamp.from(clock.instant()), g);

        drainMail();

        assertThat(mailsTo(CAROL)).isEmpty();
        assertThat(allMailJobs()).isZero();
    }

    @Test
    @DisplayName("NTF-32b2: 메일 할 일이 남았는데 그 스페이스가 삭제 상태면 0통, 할 일 0건(정책 11.3 제5항)")
    void spaceDeletedBeforeSending() throws Exception {
        carolTurnJob();
        // 진행 중 인계가 있으면 API로 스페이스를 지울 수 없으므로 삭제 상태를 바로 만든다 (경계 케이스)
        jdbcTemplate.update("UPDATE space SET deleted_at = ? WHERE id = ?", Timestamp.from(clock.instant()), s);

        drainMail();

        assertThat(mailsTo(CAROL)).isEmpty();
        assertThat(allMailJobs()).isZero();
    }

    // --- 처리기 ---

    @Test
    @DisplayName("NTF-32c: 처리기 두 개가 동시에 claim하면 한쪽만 가져간다")
    void concurrentClaim() throws Exception {
        carolTurnJob();
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        List<Optional<Long>> claimed = new ArrayList<>();

        try (ExecutorService executor = Executors.newFixedThreadPool(2)) {
            List<Future<Optional<Long>>> futures = new ArrayList<>();
            for (int i = 0; i < 2; i++) {
                futures.add(executor.submit(() -> {
                    ready.countDown();
                    start.await(5, TimeUnit.SECONDS);
                    return mailWorker.claim();
                }));
            }
            assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
            start.countDown();
            for (Future<Optional<Long>> future : futures) {
                claimed.add(future.get(10, TimeUnit.SECONDS));
            }
        }

        assertThat(claimed.stream().filter(Optional::isPresent)).hasSize(1);
        assertThat(onlyJob().get("status")).isEqualTo("RUNNING");
    }

    @Test
    @DisplayName("NTF-32d: 메일 서버 오류에 수신 주소가 들어 있어도 DB에는 last_error_code=SEND_FAILED만 남는다")
    void errorDetailsAreNotStored() throws Exception {
        carolTurnJob();
        mailSender.failTimes(1, () -> new MailSendException("550 rejected recipient " + CAROL));

        drainMail();

        assertThat(onlyJob().get("last_error_code")).isEqualTo("SEND_FAILED");
        String row = jdbcTemplate.queryForObject("SELECT row_to_json(m)::text FROM notification_mail m", String.class);
        assertThat(row).doesNotContain(CAROL, "rejected", "550");
    }

    @Test
    @DisplayName("NTF-33: 메일 서버 장애면 1분, 2분 … 대기를 두 배로 늘려 재시도하고, 상한(5회)에 닿으면 FAILED로 더 가져가지 않는다. 알림은 남는다")
    void retryWithBackoff() throws Exception {
        mailSender.failTimes(Integer.MAX_VALUE, () -> new MailSendException("mail server down"));
        carolTurnJob();

        Duration wait = Duration.ofMinutes(1);
        for (int attempt = 1; attempt < 5; attempt++) {
            drainMail();
            Map<String, Object> job = onlyJob();
            assertThat(job.get("attempts")).isEqualTo(attempt);
            assertThat(job.get("status")).isEqualTo("PENDING");
            assertThat(job.get("last_error_code")).isEqualTo("SEND_FAILED");
            assertThat(instant(job, "next_attempt_at")).as("%d번째 실패 뒤 대기", attempt)
                    .isEqualTo(clock.instant().plus(wait));
            clock.advance(wait);
            wait = wait.multipliedBy(2);
        }
        drainMail();

        Map<String, Object> failed = onlyJob();
        assertThat(failed.get("status")).isEqualTo("FAILED");
        assertThat(failed.get("attempts")).isEqualTo(5);
        clock.advance(Duration.ofDays(1));
        assertThat(drainMail()).isZero();
        assertThat(onlyJob().get("attempts")).isEqualTo(5);
        assertThat(notificationRows(carol, "SIGNATURE_TURN")).isOne();
    }

    @Test
    @DisplayName("NTF-33a: 첫 실패 뒤 메일 서버가 복구되면 대기 시간 전에는 0통, 대기 시간 뒤 1통, 할 일 0건")
    void recoversAfterBackoff() throws Exception {
        carolTurnJob();
        mailSender.failTimes(1, () -> new MailSendException("mail server down"));
        drainMail();

        clock.advance(Duration.ofSeconds(59));
        drainMail();
        assertThat(mailsTo(CAROL)).isEmpty();

        clock.advance(Duration.ofSeconds(1));
        drainMail();
        assertThat(mailsTo(CAROL)).hasSize(1);
        assertThat(allMailJobs()).isZero();
    }

    @Test
    @DisplayName("NTF-34 ①: 오래된 RUNNING 할 일(시도 < 상한)은 다시 가져가 보낸다")
    void staleRunningIsRetried() throws Exception {
        carolTurnJob();
        jdbcTemplate.update("UPDATE notification_mail SET status = 'RUNNING', attempts = 1, updated_at = ?",
                Timestamp.from(clock.instant().minus(Duration.ofMinutes(11))));

        drainMail();

        assertThat(mailsTo(CAROL)).hasSize(1);
        assertThat(allMailJobs()).isZero();
    }

    @Test
    @DisplayName("NTF-34 (경계): 타임아웃 전(9분 59초)인 RUNNING 할 일은 건드리지 않는다")
    void freshRunningIsLeftAlone() throws Exception {
        carolTurnJob();
        jdbcTemplate.update("UPDATE notification_mail SET status = 'RUNNING', attempts = 1, updated_at = ?",
                Timestamp.from(clock.instant().minus(Duration.ofMinutes(10)).plusSeconds(1)));

        drainMail();

        assertThat(mailsTo(CAROL)).isEmpty();
        assertThat(onlyJob().get("status")).isEqualTo("RUNNING");
        assertThat(onlyJob().get("attempts")).isEqualTo(1);
    }

    @Test
    @DisplayName("NTF-34 ②: 오래된 RUNNING 할 일(시도 = 상한)은 FAILED로 마감하고 보내지 않는다")
    void staleRunningAtLimitFails() throws Exception {
        carolTurnJob();
        jdbcTemplate.update("UPDATE notification_mail SET status = 'RUNNING', attempts = 5, updated_at = ?",
                Timestamp.from(clock.instant().minus(Duration.ofMinutes(11))));

        drainMail();

        assertThat(mailsTo(CAROL)).isEmpty();
        assertThat(onlyJob().get("status")).isEqualTo("FAILED");
    }

    @Test
    @DisplayName("NTF-34a ②: 두 건 중 한 건의 발송에서 예상하지 못한 예외가 나면 그 건은 PENDING·시도 1·대기 적용, 다른 건은 보낸다")
    void unexpectedExceptionIsRetried() throws Exception {
        carolTurnJob();
        long other = startInS2();
        signOk(ERIN, other);
        greenMail.purgeEmailFromAllMailboxes();
        mailSender.failTimes(1, () -> new IllegalStateException("unexpected (test)"));

        drainMail();

        assertThat(greenMail.getReceivedMessages()).hasSize(1);
        Map<String, Object> left = onlyJob();
        assertThat(left.get("status")).isEqualTo("PENDING");
        assertThat(left.get("attempts")).isEqualTo(1);
        assertThat(instant(left, "next_attempt_at")).isEqualTo(clock.instant().plus(Duration.ofMinutes(1)));
    }

    // --- 메일 종류가 아닌 알림 ---

    @Test
    @DisplayName("NTF-35: 메일 종류가 아닌 알림(초대, 수락, 지정, 해제, 양도, 삭제 요청·승인·거절·만료, 시작, 취소, 제거)은 메일 할 일 0건")
    void nonMailTypesHaveNoMailJob() throws Exception {
        createUser(ERIN, "에린", null);
        long invitation = invite(ALICE, g, ERIN);
        post("/api/v1/invitations/" + invitation + "/accept", ERIN, null).andExpect(status().is2xxSuccessful());
        createUser(FRANK, "프랭크", null);
        long declined = invite(ALICE, g, FRANK);
        post("/api/v1/invitations/" + declined + "/decline", FRANK, null).andExpect(status().isNoContent());
        long erin = jdbcTemplate.queryForObject("SELECT id FROM users WHERE email = ?", Long.class, ERIN);
        assign(alice, s2, erin);
        requestDeletionOk(ALICE, s2);
        rejectDeletion(ERIN, s2).andExpect(status().isNoContent());
        requestDeletionOk(ALICE, s2);
        approveDeletion(ERIN, s2).andExpect(status().isNoContent());
        long cancelled = startByBob();
        rejectOk(BOB, cancelled);
        startOk(BOB, s, CAROL);
        passExpiry();
        expiryJob.run();
        forceReassignTo(dave);
        requestDeletionOk(ALICE, s);
        clock.advance(DELETION_REQUEST_EXPIRY);
        deletionExpiryJob.run();
        removeMemberOk(g, bob);
        transferOk(dave);

        List<String> created = jdbcTemplate.queryForList("SELECT DISTINCT type FROM notification", String.class);
        assertThat(created).contains("INVITED", "INVITATION_ACCEPTED", "INVITATION_DECLINED", "ASSIGNED", "UNASSIGNED",
                "SPACE_DELETION_REQUESTED", "SPACE_DELETION_REJECTED", "SPACE_DELETION_APPROVED",
                "SPACE_DELETION_EXPIRED", "HANDOVER_STARTED", "HANDOVER_CANCELLED", "MEMBER_REMOVED",
                "OWNER_TRANSFERRED");
        assertThat(allMailJobs()).isZero();
    }

    @Test
    @DisplayName("NTF-34a ①: 두 건 중 한 건의 발송 직전 확인에서 예상하지 못한 예외가 나도 그 건은 PENDING·시도 1·대기 적용, 다른 건은 보낸다")
    void unexpectedExceptionInCheckIsRetried() throws Exception {
        carolTurnJob();
        long other = startInS2();
        signOk(ERIN, other);
        greenMail.purgeEmailFromAllMailboxes();
        doThrow(new IllegalStateException("unexpected (test)")).doCallRealMethod().when(recipients).canMail(anyLong());

        drainMail();

        assertThat(greenMail.getReceivedMessages()).hasSize(1);
        Map<String, Object> left = onlyJob();
        assertThat(left.get("status")).isEqualTo("PENDING");
        assertThat(left.get("attempts")).isEqualTo(1);
        assertThat(instant(left, "next_attempt_at")).isEqualTo(clock.instant().plus(Duration.ofMinutes(1)));
    }

    @Test
    @DisplayName("NTF-35: 초대 취소, 멤버 이탈, 삭제 요청 철회, 그룹 삭제 알림은 메일 할 일 0건")
    void addedNonMailTypesHaveNoMailJob() throws Exception {
        createUser(ERIN, "에린", null);
        long invitation = invite(ALICE, g, ERIN);
        delete("/api/v1/groups/" + g + "/invitations/" + invitation, ALICE).andExpect(status().isNoContent());
        leaveOk(DAVE, g);
        requestDeletionOk(ALICE, s);
        delete("/api/v1/spaces/" + s + "/deletion-request", ALICE).andExpect(status().isNoContent());
        long g2 = createGroup(alice, "G2");
        join(g2, alice, carol);
        deleteGroupOk(g2, "G2");

        List<String> created = jdbcTemplate.queryForList("SELECT DISTINCT type FROM notification", String.class);
        assertThat(created).contains("INVITATION_CANCELLED", "MEMBER_LEFT", "SPACE_DELETION_WITHDRAWN", "GROUP_DELETED");
        assertThat(allMailJobs()).isZero();
    }

    @Test
    @DisplayName("NTF-35: 인계 완료 알림은 메일 할 일을 만들지 않는다")
    void completionHasNoMailJob() throws Exception {
        long id = toAdminTurn();
        jdbcTemplate.update("DELETE FROM notification_mail");

        signOk(ALICE, id);

        assertThat(notificationRows(carol, "HANDOVER_COMPLETED")).isOne();
        assertThat(allMailJobs()).isZero();
    }
}
