package com.back.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.back.support.NotificationTestSupport;
import com.back.support.QueryCounter;
import com.jayway.jsonpath.JsonPath;
import java.sql.Timestamp;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpMethod;

/**
 * 알림 목록과 읽음, 볼 수 없게 된 대상의 가림 (정책 11.2, 4.3 제5항, TEST_SPEC 11.2).
 */
class NotificationApiTest extends NotificationTestSupport {

    private static final String UNREAD = NOTIFICATIONS + "/unread-count";
    private static final String READ_ALL = NOTIFICATIONS + "/read-all";

    @Autowired
    QueryCounter queryCounter;

    private static String read(long id) {
        return NOTIFICATIONS + "/" + id + "/read";
    }

    /** carol에게 INVITED → HANDOVER_STARTED → SIGNATURE_TURN 순서로 실제 알림 3건을 만든다. 인계 id */
    private long threeForCarol() throws Exception {
        long g2 = createGroup(alice, "G2");
        invite(ALICE, g2, CAROL);
        long id = startByBob();
        signOk(BOB, id);
        jdbcTemplate.update("DELETE FROM notification WHERE recipient_id <> ?", carol);
        assertThat(notificationRows(carol)).isEqualTo(3);
        return id;
    }

    private long unread(String email) throws Exception {
        String body = get(UNREAD, email).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return ((Number) JsonPath.read(body, "$.count")).longValue();
    }

    private long insertFor(long recipientId, String type) {
        return insertNotification(recipientId, type, alice, g, s, null, null, "SPACE", clock.instant());
    }

    // --- 목록 ---

    @Test
    @DisplayName("NTF-20: size=2로 최신 2건과 nextCursor, 이어서 나머지 1건과 nextCursor=null. 항목 형식 {id, type, message, target, read, createdAt}")
    void cursorPages() throws Exception {
        threeForCarol();

        String first = get(NOTIFICATIONS + "?size=2", CAROL).andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].type").value("SIGNATURE_TURN"))
                .andExpect(jsonPath("$.items[1].type").value("HANDOVER_STARTED"))
                .andExpect(jsonPath("$.items[0].read").value(false))
                .andExpect(jsonPath("$.items[0].message").isString())
                .andExpect(jsonPath("$.items[0].target.type").value("HANDOVER"))
                .andExpect(jsonPath("$.items[0].createdAt").isString())
                .andReturn().getResponse().getContentAsString();
        long secondId = ((Number) JsonPath.read(first, "$.items[1].id")).longValue();
        long firstId = ((Number) JsonPath.read(first, "$.items[0].id")).longValue();
        assertThat(firstId).isGreaterThan(secondId);
        assertThat(((Number) JsonPath.read(first, "$.nextCursor")).longValue()).isEqualTo(secondId);
        Map<String, Object> item = JsonPath.read(first, "$.items[0]");
        assertThat(item).containsOnlyKeys("id", "type", "message", "target", "read", "createdAt");

        get(NOTIFICATIONS + "?size=2&cursor=" + secondId, CAROL).andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].type").value("INVITED"))
                .andExpect(jsonPath("$.nextCursor").doesNotExist());
    }

    @Test
    @DisplayName("NTF-20a: bob의 목록에 carol 것은 없고, mallory는 빈 목록")
    void onlyOwnNotifications() throws Exception {
        threeForCarol();
        insertFor(bob, "ASSIGNED");

        List<Object> carolIds = JsonPath.read(notificationsBody(CAROL), "$.items[*].id");
        List<Object> bobIds = JsonPath.read(notificationsBody(BOB), "$.items[*].id");
        assertThat(bobIds).hasSize(1).doesNotContainAnyElementsOf(carolIds);
        assertThat(notifications(MALLORY)).isEmpty();
    }

    @Test
    @DisplayName("NTF-20b: 알림이 없으면 빈 목록과 nextCursor=null, 안 읽은 수 0, 모두 읽음 204")
    void emptyList() throws Exception {
        get(NOTIFICATIONS, MALLORY).andExpect(status().isOk())
                .andExpect(jsonPath("$.items").isEmpty())
                .andExpect(jsonPath("$.nextCursor").doesNotExist());
        assertThat(unread(MALLORY)).isZero();
        post(READ_ALL, MALLORY, null).andExpect(status().isNoContent());
    }

    @Test
    @DisplayName("NTF-20c: cursor=0 / cursor=-1이면 200 빈 목록")
    void nonPositiveCursor() throws Exception {
        threeForCarol();

        get(NOTIFICATIONS + "?cursor=0", CAROL).andExpect(status().isOk()).andExpect(jsonPath("$.items").isEmpty());
        get(NOTIFICATIONS + "?cursor=-1", CAROL).andExpect(status().isOk()).andExpect(jsonPath("$.items").isEmpty());
    }

    // --- 읽음 ---

    @Test
    @DisplayName("NTF-21: 안 읽은 수 3 → 하나 읽음 → 2 → 같은 것 다시 읽음(읽은 시각 그대로) → 모두 읽음 → 0, 목록의 read가 바뀐다")
    void readFlow() throws Exception {
        threeForCarol();
        long first = ((Number) notifications(CAROL).getFirst().get("id")).longValue();

        assertThat(unread(CAROL)).isEqualTo(3);
        post(read(first), CAROL, null).andExpect(status().isNoContent());
        assertThat(unread(CAROL)).isEqualTo(2);
        Timestamp readAt = readAt(first);
        assertThat(readAt).isNotNull();

        clock.advance(Duration.ofMinutes(5));
        post(read(first), CAROL, null).andExpect(status().isNoContent());
        assertThat(readAt(first)).as("다시 읽어도 읽은 시각은 그대로").isEqualTo(readAt);
        assertThat(notifications(CAROL).getFirst().get("read")).isEqualTo(true);

        post(READ_ALL, CAROL, null).andExpect(status().isNoContent());
        assertThat(unread(CAROL)).isZero();
        assertThat(notifications(CAROL)).allSatisfy(n -> assertThat(n.get("read")).isEqualTo(true));
    }

    @Test
    @DisplayName("NTF-21a: carol이 모두 읽음을 해도 bob의 안 읽은 수 2는 그대로")
    void readAllIsOwnOnly() throws Exception {
        threeForCarol();
        insertFor(bob, "ASSIGNED");
        insertFor(bob, "ASSIGNED");

        post(READ_ALL, CAROL, null).andExpect(status().isNoContent());

        assertThat(unread(BOB)).isEqualTo(2);
    }

    @Test
    @DisplayName("NTF-22: 남의 알림 / 없는 id / 90일 정리로 지워진 id를 읽으면 404 NOTIFICATION_NOT_FOUND, bob의 알림은 안 읽음 그대로")
    void readNotFound() throws Exception {
        long n = insertFor(bob, "ASSIGNED");
        long old = insertNotification(bob, "ASSIGNED", alice, g, s, null, null, "SPACE",
                clock.instant().minus(NOTIFICATION_RETENTION));
        purgeService.purgeExpired();

        for (var request : List.of(read(n), read(999_999), read(old))) {
            post(request, request.equals(read(n)) ? CAROL : BOB, null).andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value("NOTIFICATION_NOT_FOUND"));
        }
        assertThat(readAt(n)).isNull();
    }

    @Test
    @DisplayName("NTF-23: 비로그인 401 UNAUTHENTICATED, size=0·101·abc·cursor=abc·{id}=abc는 400 INVALID_INPUT")
    void authAndValidation() throws Exception {
        for (var path : List.of(NOTIFICATIONS, UNREAD)) {
            get(path, ANON).andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
        }
        for (var path : List.of(read(1), READ_ALL)) {
            post(path, ANON, null).andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
        }
        for (var query : List.of("size=0", "size=101", "size=abc", "cursor=abc")) {
            get(NOTIFICATIONS + "?" + query, CAROL).andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
        }
        call(HttpMethod.POST, NOTIFICATIONS + "/abc/read", CAROL, null).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
    }

    @Test
    @DisplayName("NTF-23a: size=1이면 1건과 nextCursor, size=100이면 3건과 nextCursor=null")
    void sizeBounds() throws Exception {
        threeForCarol();

        get(NOTIFICATIONS + "?size=1", CAROL).andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.nextCursor").isNumber());
        get(NOTIFICATIONS + "?size=100", CAROL).andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(3))
                .andExpect(jsonPath("$.nextCursor").doesNotExist());
    }

    // --- 가림 (정책 4.3 제5항) ---

    @Test
    @DisplayName("NTF-24 ①: S가 양쪽 동의로 삭제되면 bob·carol의 S 알림은 일반 문구·대상 없음, S 이름 없음. dave의 G 알림은 그대로")
    void maskedAfterSpaceDeletion() throws Exception {
        renameSpace(s, "회계자료");
        long h = endedHandoverForCarol();
        insertFor(bob, "ASSIGNED");
        insertNotification(dave, "OWNER_TRANSFERRED", alice, g, null, null, null, "GROUP", clock.instant());

        requestDeletionOk(ALICE, s);
        approveDeletion(BOB, s).andExpect(status().isNoContent());

        assertMasked(only(BOB, "ASSIGNED"));
        assertMasked(only(CAROL, "HANDOVER_STARTED"));
        assertThat(notificationsBody(BOB)).doesNotContain("회계자료");
        assertThat(notificationsBody(CAROL)).doesNotContain("회계자료");
        Map<String, Object> toDave = only(DAVE, "OWNER_TRANSFERRED");
        assertThat(message(toDave)).contains("'G' 그룹");
        assertTarget(toDave, "GROUP", g);
        assertThat(h).isPositive();
    }

    @Test
    @DisplayName("NTF-24 ②: G가 삭제되면 G·S 관련 알림 모두 일반 문구와 대상 없음. 이때 생긴 그룹 삭제 알림만 G 이름(대상 없음)")
    void maskedAfterGroupDeletion() throws Exception {
        endedHandoverForCarol();
        insertFor(bob, "ASSIGNED");
        insertNotification(dave, "OWNER_TRANSFERRED", alice, g, null, null, null, "GROUP", clock.instant());

        deleteGroupOk(g, "G");

        for (String email : List.of(BOB, CAROL, DAVE)) {
            List<Map<String, Object>> all = notifications(email);
            assertThat(all).filteredOn(n -> !"GROUP_DELETED".equals(n.get("type")))
                    .isNotEmpty().allSatisfy(NotificationTestSupport::assertMasked);
            Map<String, Object> deleted = only(email, "GROUP_DELETED");
            assertThat(message(deleted)).contains("'G' 그룹");
            assertNoTarget(deleted);
        }
    }

    @Test
    @DisplayName("NTF-24a: S 이름을 바꾸면 bob의 알림 문구에 새 이름")
    void currentSpaceName() throws Exception {
        insertFor(bob, "ASSIGNED");

        renameSpace(s, "새이름");

        assertThat(message(only(BOB, "ASSIGNED"))).contains("'새이름'");
    }

    @Test
    @DisplayName("NTF-24b: 취소 알림(대상 없음)을 받은 carol이 그 인계를 조회하면 404")
    void cancelledHandoverStaysHidden() throws Exception {
        long h = endedHandoverForCarol();

        assertNoTarget(only(CAROL, "HANDOVER_CANCELLED"));
        get(handoverUrl(h), CAROL).andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("NTF-24c: S2 담당에서 해제되고 G에서 이탈한 dave의 G 관련 알림은 모두 일반 문구, 새 이름·옛 이름 모두 없음")
    void maskedAfterLeaving() throws Exception {
        assign(alice, s2, dave);
        forceReassign(s2, null);
        leaveOk(DAVE, g);

        renameSpace(s2, "새스페이스");
        renameGroup(g, "NewG");

        assertThat(notifications(DAVE)).hasSize(2).allSatisfy(NotificationTestSupport::assertMasked);
        assertThat(notificationsBody(DAVE)).doesNotContain("새스페이스", "NewG", "S2", "'G'");
    }

    @Test
    @DisplayName("NTF-24d ①: 초대 대기 중이면 G 이름과 이동 대상 초대")
    void invitationPending() throws Exception {
        createUser(ERIN, "에린", null);
        long invitation = invite(ALICE, g, ERIN);

        Map<String, Object> n = only(ERIN, "INVITED");
        assertThat(message(n)).contains("'G' 그룹");
        assertTarget(n, "INVITATION", invitation);
    }

    @Test
    @DisplayName("NTF-24d ②: 거절 / 취소 / 7일이 지난 초대의 알림은 일반 문구, 대상 없음")
    void invitationNoLongerPending() throws Exception {
        createUser(ERIN, "에린", null);
        long declined = invite(ALICE, g, ERIN);
        post("/api/v1/invitations/" + declined + "/decline", ERIN, null).andExpect(status().isNoContent());
        assertMasked(only(ERIN, "INVITED"));

        long g2 = createGroup(alice, "G2");
        long cancelled = invite(ALICE, g2, ERIN);
        delete("/api/v1/groups/" + g2 + "/invitations/" + cancelled, ALICE).andExpect(status().isNoContent());
        assertThat(ofType(ERIN, "INVITED")).as("거절·취소 직후").hasSize(2)
                .allSatisfy(NotificationTestSupport::assertMasked);

        long g3 = createGroup(alice, "G3");
        long expiring = invite(ALICE, g3, ERIN);
        clock.advance(Duration.ofDays(7).minusSeconds(1));
        assertTarget(ofType(ERIN, "INVITED").getFirst(), "INVITATION", expiring);

        clock.advance(Duration.ofSeconds(1));
        assertThat(ofType(ERIN, "INVITED")).as("만료 시각 정각부터 가림").hasSize(3)
                .allSatisfy(NotificationTestSupport::assertMasked);
    }

    @Test
    @DisplayName("NTF-24d ③: 초대를 수락해 G 멤버가 되면 G 이름과 이동 대상 초대 그대로")
    void invitationAcceptedStaysVisible() throws Exception {
        createUser(ERIN, "에린", null);
        long invitation = invite(ALICE, g, ERIN);
        post("/api/v1/invitations/" + invitation + "/accept", ERIN, null).andExpect(status().is2xxSuccessful());

        Map<String, Object> n = only(ERIN, "INVITED");
        assertThat(message(n)).contains("'G' 그룹");
        assertTarget(n, "INVITATION", invitation);
    }

    @Test
    @DisplayName("NTF-25: 삭제를 요청한 bob이 인계로 담당에서 벗어나 탈퇴하면 alice의 알림 문구가 '밥 (탈퇴)님이'")
    void withdrawnActorName() throws Exception {
        requestDeletionOk(BOB, s);
        completeByBob();
        withdraw(BOB).andExpect(status().is2xxSuccessful());

        assertThat(message(only(ALICE, "SPACE_DELETION_REQUESTED"))).contains("밥 (탈퇴)님이");
    }

    @Test
    @DisplayName("NTF-25a: 인계 완료 뒤 bob이 탈퇴하면 alice의 시작 알림 문구가 '밥 (탈퇴) → 캐럴'")
    void withdrawnAssignorName() throws Exception {
        completeByBob();
        withdraw(BOB).andExpect(status().is2xxSuccessful());

        assertThat(message(only(ALICE, "HANDOVER_STARTED"))).contains("밥 (탈퇴) → 캐럴");
    }

    // --- 쿼리 수 (NFR-04) ---

    @Test
    @DisplayName("NTF-26: 알림 1건과 30건(종류 섞음, 삭제된 대상 포함)의 목록 SQL 수가 같고, 안 읽은 수는 SQL 1회")
    void constantQueries() throws Exception {
        long h = endedHandoverForCarol();
        clearNotifications();
        insertFor(carol, "ASSIGNED");
        get(NOTIFICATIONS + "?size=50", CAROL).andExpect(status().isOk());
        int small = measure();

        long g2 = createGroup(alice, "G2");
        long s9 = createSpace(alice, g2, "S9");
        long invitation = invite(ALICE, g2, CAROL);
        jdbcTemplate.update("UPDATE space SET deleted_at = ? WHERE id = ?", Timestamp.from(clock.instant()), s9);
        String[] types = {"ASSIGNED", "HANDOVER_STARTED", "HANDOVER_CANCELLED", "INVITED", "OWNER_TRANSFERRED",
                "SPACE_DELETION_REQUESTED"};
        clearNotifications();
        for (int i = 0; i < 30; i++) {
            String type = types[i % types.length];
            switch (type) {
                case "HANDOVER_STARTED", "HANDOVER_CANCELLED" ->
                        insertNotification(carol, type, bob, g, s, h, null, "HANDOVER", clock.instant());
                case "INVITED" -> insertNotification(carol, type, alice, g2, null, null, invitation, "INVITATION",
                        clock.instant());
                case "OWNER_TRANSFERRED" -> insertNotification(carol, type, alice, g, null, null, null, "GROUP",
                        clock.instant());
                case "SPACE_DELETION_REQUESTED" -> insertNotification(carol, type, alice, g2, s9, null, null, "SPACE",
                        clock.instant());
                default -> insertFor(carol, type);
            }
        }
        int large = measure();

        assertThat(lastItems).isEqualTo(30);
        assertThat(small).as("카운터가 SQL을 센다").isPositive();
        assertThat(large).as("1건일 때 SQL %d회, 30건일 때 SQL %d회", small, large).isEqualTo(small);

        queryCounter.reset();
        get(UNREAD, CAROL).andExpect(status().isOk());
        assertThat(queryCounter.count()).as("안 읽은 수").isOne();
    }

    private int lastItems;

    private int measure() throws Exception {
        queryCounter.reset();
        String body = get(NOTIFICATIONS + "?size=50", CAROL).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        int queries = queryCounter.count();
        List<?> items = JsonPath.read(body, "$.items");
        lastItems = items.size();
        return queries;
    }

    /** bob → carol 인계를 시작하고 bob이 거부(취소)한다. carol은 시작·취소 알림을 받는다. 인계 id */
    private long endedHandoverForCarol() throws Exception {
        long id = startByBob();
        rejectOk(BOB, id);
        return id;
    }

    private Timestamp readAt(long id) {
        return jdbcTemplate.queryForObject("SELECT read_at FROM notification WHERE id = ?", Timestamp.class, id);
    }
}
