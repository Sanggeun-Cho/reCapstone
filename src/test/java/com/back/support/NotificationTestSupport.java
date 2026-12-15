package com.back.support;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.back.handover.application.HandoverExpiryReminderJob;
import com.back.notification.application.NotificationMailWorker;
import com.back.notification.application.NotificationPublisher;
import com.back.space.application.SpaceDeletionExpiryJob;
import com.jayway.jsonpath.JsonPath;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.ResultActions;

/**
 * 알림 테스트 베이스 (TEST_SPEC 11장). 픽스처는 {@link GroupTestSupport}와 같고, 인계·챗봇 도우미를 함께 쓴다.
 * "알림"은 그 사람의 {@code GET /notifications} 결과, "메일 할 일"은 {@code notification_mail} 행이다.
 */
public abstract class NotificationTestSupport extends ChatTestSupport {

    protected static final String NOTIFICATIONS = "/api/v1/notifications";
    protected static final String ERIN = "erin@example.com";
    protected static final String FRANK = "frank@example.com";
    protected static final DateTimeFormatter DEADLINE =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm").withZone(ZoneId.of("Asia/Seoul"));
    /** 삭제 요청 승인 기한 (정책 3.4 제4항) */
    protected static final Duration DELETION_REQUEST_EXPIRY = Duration.ofDays(7);
    /** 삭제된 그룹·스페이스의 보관 기간 (정책 3.5) */
    protected static final Duration RETENTION = Duration.ofDays(30);
    /** 알림 보관 기간 (정책 11.2 제3항) */
    protected static final Duration NOTIFICATION_RETENTION = Duration.ofDays(90);

    @Autowired
    protected NotificationMailWorker mailWorker;

    @Autowired
    protected NotificationPublisher publisher;

    @Autowired
    protected HandoverExpiryReminderJob reminderJob;

    @Autowired
    protected SpaceDeletionExpiryJob deletionExpiryJob;


    /** 픽스처(초대·수락·담당자 지정)가 만든 알림은 지우고 시작한다. 각 케이스는 자기 행위로 생긴 알림만 본다 */
    @BeforeEach
    void clearFixtureNotifications() {
        clearNotifications();
    }

    protected void clearNotifications() {
        jdbcTemplate.update("DELETE FROM notification");
    }

    // --- 알림 조회 ---

    /** 그 사람의 알림 (최신순, 최대 100건) */
    protected List<Map<String, Object>> notifications(String email) throws Exception {
        String body = get(NOTIFICATIONS + "?size=100", email).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.items");
    }

    protected String notificationsBody(String email) throws Exception {
        return get(NOTIFICATIONS + "?size=100", email).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
    }

    protected List<String> types(String email) throws Exception {
        return notifications(email).stream().map(n -> (String) n.get("type")).toList();
    }

    protected List<Map<String, Object>> ofType(String email, String type) throws Exception {
        return notifications(email).stream().filter(n -> type.equals(n.get("type"))).toList();
    }

    /** 그 종류의 알림이 정확히 한 건이어야 한다 */
    protected Map<String, Object> only(String email, String type) throws Exception {
        List<Map<String, Object>> found = ofType(email, type);
        assertThat(found).as("%s의 %s 알림", email, type).hasSize(1);
        return found.getFirst();
    }

    protected static String message(Map<String, Object> notification) {
        return (String) notification.get("message");
    }

    @SuppressWarnings("unchecked")
    protected static Map<String, Object> target(Map<String, Object> notification) {
        return (Map<String, Object>) notification.get("target");
    }

    protected static void assertTarget(Map<String, Object> notification, String type, long id) {
        Map<String, Object> target = target(notification);
        assertThat(target).as("이동 대상").isNotNull();
        assertThat(target.get("type")).isEqualTo(type);
        assertThat(((Number) target.get("id")).longValue()).isEqualTo(id);
    }

    protected static void assertNoTarget(Map<String, Object> notification) {
        assertThat(target(notification)).as("이동 대상 없음").isNull();
    }

    /** 볼 수 없게 된 대상의 일반 문구 (이슈 #39 "알림 문구") */
    protected static final String MASKED = "더 이상 볼 수 없는 그룹이나 스페이스에 관한 알림입니다.";

    protected static void assertMasked(Map<String, Object> notification) {
        assertThat(message(notification)).isEqualTo(MASKED);
        assertNoTarget(notification);
    }

    // --- DB 확인 ---

    protected long notificationRows(long userId) {
        return count("SELECT count(*) FROM notification WHERE recipient_id = ?", userId);
    }

    protected long notificationRows(long userId, String type) {
        return count("SELECT count(*) FROM notification WHERE recipient_id = ? AND type = ?", userId, type);
    }

    protected long allNotificationRows() {
        return count("SELECT count(*) FROM notification");
    }

    protected long mailJobs(long userId) {
        return count("""
                SELECT count(*) FROM notification_mail m JOIN notification n ON n.id = m.notification_id
                WHERE n.recipient_id = ?""", userId);
    }

    protected long allMailJobs() {
        return count("SELECT count(*) FROM notification_mail");
    }

    protected Map<String, Object> mailJobOf(long userId) {
        return jdbcTemplate.queryForMap("""
                SELECT m.* FROM notification_mail m JOIN notification n ON n.id = m.notification_id
                WHERE n.recipient_id = ?""", userId);
    }

    protected int drainMail() {
        return mailWorker.drain();
    }

    protected void setMailEnabled(long userId, boolean enabled) {
        jdbcTemplate.update("UPDATE users SET notification_mail_enabled = ? WHERE id = ?", enabled, userId);
    }

    /** 알림을 바로 넣는다. 알림 id */
    protected long insertNotification(long recipientId, String type, Long actorId, Long groupId, Long spaceId,
            Long handoverId, Long invitationId, String targetType, Instant createdAt) {
        return jdbcTemplate.queryForObject("""
                INSERT INTO notification (recipient_id, type, actor_id, group_id, space_id, handover_id, invitation_id,
                                          target_type, created_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?) RETURNING id""", Long.class, recipientId, type, actorId, groupId,
                spaceId, handoverId, invitationId, targetType, Timestamp.from(createdAt));
    }

    /** 메일 할 일을 바로 넣는다 */
    protected void insertMailJob(long notificationId, String status, int attempts, Instant updatedAt) {
        jdbcTemplate.update("""
                INSERT INTO notification_mail (notification_id, status, attempts, next_attempt_at, created_at, updated_at)
                VALUES (?, ?, ?, ?, ?, ?)""", notificationId, status, attempts, Timestamp.from(clock.instant()),
                Timestamp.from(updatedAt), Timestamp.from(updatedAt));
    }

    // --- 시각 ---

    /** 시계를 앞으로 옮겨 그 시각으로 둔다 */
    protected void moveTo(Instant instant) {
        Duration delta = Duration.between(clock.instant(), instant);
        assertThat(delta.isNegative()).as("시계는 앞으로만 간다").isFalse();
        clock.advance(delta);
    }

    protected static String deadline(Instant instant) {
        return DEADLINE.format(instant);
    }

    // --- 행위 ---

    protected long invite(String ownerEmail, long groupId, String email) throws Exception {
        String body = post("/api/v1/groups/" + groupId + "/invitations", ownerEmail, body("\"email\":\"" + email + "\""))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return ((Number) JsonPath.read(body, "$.id")).longValue();
    }

    protected ResultActions transfer(long groupId, long toUserId) throws Exception {
        return post("/api/v1/groups/" + groupId + "/owner-transfer", ALICE,
                body("\"userId\":" + toUserId + "," + REAUTH));
    }

    protected void transferOk(long toUserId) throws Exception {
        transfer(g, toUserId).andExpect(status().isOk());
    }

    protected ResultActions requestDeletion(String email, long spaceId) throws Exception {
        return post("/api/v1/spaces/" + spaceId + "/deletion-request", email, body(REAUTH));
    }

    protected void requestDeletionOk(String email, long spaceId) throws Exception {
        requestDeletion(email, spaceId).andExpect(status().is2xxSuccessful());
    }

    protected ResultActions approveDeletion(String email, long spaceId) throws Exception {
        return post("/api/v1/spaces/" + spaceId + "/deletion-request/approve", email, body(REAUTH));
    }

    protected ResultActions rejectDeletion(String email, long spaceId) throws Exception {
        return post("/api/v1/spaces/" + spaceId + "/deletion-request/reject", email, body("\"reason\":\"아직 필요\""));
    }

    protected void deleteGroupOk(long groupId, String name) throws Exception {
        post("/api/v1/groups/" + groupId + "/deletion", ALICE, body("\"confirmName\":\"" + name + "\"," + REAUTH))
                .andExpect(status().is2xxSuccessful());
    }

    protected ResultActions withdraw(String email) throws Exception {
        return post("/api/v1/users/me/withdrawal", email, body("\"password\":\"" + PASSWORD + "\""));
    }

    protected void leaveOk(String email, long groupId) throws Exception {
        delete("/api/v1/groups/" + groupId + "/members/me", email).andExpect(status().is2xxSuccessful());
    }

    protected void removeMemberOk(long groupId, long userId) throws Exception {
        delete("/api/v1/groups/" + groupId + "/members/" + userId, ALICE).andExpect(status().is2xxSuccessful());
    }

    protected void renameGroup(long groupId, String name) throws Exception {
        patch("/api/v1/groups/" + groupId, ALICE, body("\"name\":\"" + name + "\"")).andExpect(status().isOk());
    }

    /** 그룹에 새 멤버를 만들어 넣는다. 사용자 id */
    protected long newMember(String email, String name) {
        long user = createUser(email, name, null);
        join(g, alice, user);
        return user;
    }

    /** S2에서 erin(담당자) → frank 인계를 시작한다(인계자 차례). 인계 id */
    protected long startInS2() throws Exception {
        long erin = newMember(ERIN, "에린");
        newMember(FRANK, "프랭크");
        assign(alice, s2, erin);
        readyDocument(ERIN, s2);
        return startOk(ERIN, s2, FRANK);
    }

    protected Instant expiresAt(long handoverId) {
        return instantColumn(handoverId, "expires_at");
    }

    protected void renameSpace(long spaceId, String name) throws Exception {
        patch("/api/v1/spaces/" + spaceId, ALICE, body("\"name\":\"" + name + "\"")).andExpect(status().isOk());
    }
}
