package com.back.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.back.support.NotificationTestSupport;
import java.time.Instant;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 알림 정리: 90일 보관, 그룹·스페이스 영구 삭제, 탈퇴 (정책 11.2 제3항, 7.9, TEST_SPEC 11.5).
 */
class NotificationPurgeTest extends NotificationTestSupport {

    @Test
    @DisplayName("NTF-50: 만든 지 90일이 된 알림과 그 메일 할 일은 읽음 여부와 관계없이 지우고, 1초 늦게 만든 알림은 남긴다")
    void retention() {
        Instant t = clock.instant();
        long a = insertNotification(bob, "ASSIGNED", alice, g, s, null, null, "SPACE", t);
        long read = insertNotification(bob, "ASSIGNED", alice, g, s, null, null, "SPACE", t);
        jdbcTemplate.update("UPDATE notification SET read_at = ? WHERE id = ?", java.sql.Timestamp.from(t), read);
        insertMailJob(a, "FAILED", 5, t);
        long b = insertNotification(bob, "ASSIGNED", alice, g, s, null, null, "SPACE", t.plusSeconds(1));

        moveTo(t.plus(NOTIFICATION_RETENTION));
        purgeService.purgeExpired();

        assertThat(count("SELECT count(*) FROM notification WHERE id IN (?, ?)", a, read)).isZero();
        assertThat(count("SELECT count(*) FROM notification WHERE id = ?", b)).isOne();
        assertThat(allMailJobs()).isZero();
    }

    @Test
    @DisplayName("NTF-50a: 90일이 되기 1초 전에는 지우지 않는다")
    void retentionNotYet() {
        Instant t = clock.instant();
        long a = insertNotification(bob, "ASSIGNED", alice, g, s, null, null, "SPACE", t);
        insertMailJob(a, "FAILED", 5, t);
        insertNotification(bob, "ASSIGNED", alice, g, s, null, null, "SPACE", t.plusSeconds(1));

        moveTo(t.plus(NOTIFICATION_RETENTION).minusSeconds(1));
        purgeService.purgeExpired();

        assertThat(notificationRows(bob)).isEqualTo(2);
        assertThat(allMailJobs()).isOne();
    }

    @Test
    @DisplayName("NTF-51: 보관 기간이 끝난 G2(그룹·스페이스·인계·초대를 가리키는 알림)를 영구 삭제하면 G2 알림 0건, G 알림은 남는다")
    void purgedWithGroup() throws Exception {
        long g2 = createGroup(alice, "G2");
        join(g2, alice, carol);
        long s9 = createSpace(alice, g2, "S9");
        assign(alice, s9, alice);
        readyDocument(ALICE, s9);
        long h = startOk(ALICE, s9, CAROL);
        signOk(ALICE, h);
        rejectOk(CAROL, h);
        createUser(ERIN, "에린", null);
        long invitation = invite(ALICE, g2, ERIN);
        insertNotification(carol, "OWNER_TRANSFERRED", alice, g2, null, null, null, "GROUP", clock.instant());
        insertNotification(carol, "ASSIGNED", alice, g2, s9, null, null, "SPACE", clock.instant());
        insertNotification(carol, "HANDOVER_CANCELLED", carol, g2, s9, h, null, "HANDOVER", clock.instant());
        insertNotification(erin(), "INVITED", alice, g2, null, null, invitation, "INVITATION", clock.instant());
        long kept = insertNotification(bob, "ASSIGNED", alice, g, s, null, null, "SPACE", clock.instant());
        deleteGroupOk(g2, "G2");

        clock.advance(RETENTION);
        purgeService.purgeExpired();

        assertThat(count("SELECT count(*) FROM groups WHERE id = ?", g2)).isZero();
        assertThat(count("SELECT count(*) FROM notification WHERE group_id = ?", g2)).isZero();
        assertThat(count("SELECT count(*) FROM notification WHERE id = ?", kept)).isOne();
    }

    @Test
    @DisplayName("NTF-51a: 따로 삭제된 S7의 보관 기간이 끝나면 S7 알림 0건, 같은 그룹의 다른 알림은 남는다")
    void purgedWithSpace() throws Exception {
        long s7 = createSpace(alice, g, "S7");
        insertNotification(dave, "ASSIGNED", alice, g, s7, null, null, "SPACE", clock.instant());
        long kept = insertNotification(bob, "ASSIGNED", alice, g, s, null, null, "SPACE", clock.instant());
        requestDeletionOk(ALICE, s7);

        clock.advance(RETENTION);
        purgeService.purgeExpired();

        assertThat(count("SELECT count(*) FROM space WHERE id = ?", s7)).isZero();
        assertThat(count("SELECT count(*) FROM notification WHERE space_id = ?", s7)).isZero();
        assertThat(count("SELECT count(*) FROM notification WHERE id = ?", kept)).isOne();
    }

    @Test
    @DisplayName("NTF-52: dave가 탈퇴하면 dave의 알림·메일 할 일은 지워지고, dave가 행위자인 bob의 알림은 남아 '데이브 (탈퇴)'로 보인다")
    void deletedOnWithdrawal() throws Exception {
        insertNotification(dave, "ASSIGNED", alice, g, s2, null, null, "SPACE", clock.instant());
        long withJob = insertNotification(dave, "OWNER_TRANSFERRED", alice, g, null, null, null, "GROUP",
                clock.instant());
        insertMailJob(withJob, "PENDING", 0, clock.instant());
        insertNotification(bob, "SPACE_DELETION_REQUESTED", dave, g, s, null, null, "SPACE", clock.instant());

        withdraw(DAVE).andExpect(status().is2xxSuccessful());

        assertThat(notificationRows(dave)).isZero();
        assertThat(allMailJobs()).isZero();
        assertThat(message(only(BOB, "SPACE_DELETION_REQUESTED"))).contains("데이브 (탈퇴)");
    }

    private long erin() {
        return jdbcTemplate.queryForObject("SELECT id FROM users WHERE email = ?", Long.class, ERIN);
    }
}
