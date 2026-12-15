package com.back.handover;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.back.support.HandoverTestSupport;
import com.back.support.QueryCounter;
import com.jayway.jsonpath.JsonPath;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * 내 서명 차례 (S7-a, #36). 지금 자기 차례인 진행 중 인계(기한 전)를 커서로 읽는다. 관리자 차례는 그때의 OWNER의 것이다
 * (정책 5.3 제6항·제8항, 5.5).
 */
class SignatureTurnApiTest extends HandoverTestSupport {

    private static final String TURNS = "/api/v1/users/me/signature-turns";
    private static final String ERIN = "erin@example.com";

    @Autowired
    private QueryCounter queryCounter;

    private String turns(String email) throws Exception {
        return get(TURNS, email).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
    }

    private static List<Long> handoverIds(String body) {
        List<Number> raw = JsonPath.read(body, "$.items[*].handoverId");
        return raw.stream().map(Number::longValue).toList();
    }

    private void assertNoTurns(String... emails) throws Exception {
        for (String email : emails) {
            assertThat(handoverIds(turns(email))).as(email).isEmpty();
        }
    }

    /** alice가 담당자인 새 스페이스 S5 */
    private long aliceSpace() {
        long s5 = createSpace(alice, g, "S5");
        assign(alice, s5, alice);
        return s5;
    }

    @Test
    @DisplayName("TURN-01: 시작 직후 bob에게만 ASSIGNOR_TURN 1건(스페이스·그룹·당사자·시각 포함), 나머지는 빈 목록")
    void assignorTurn() throws Exception {
        long id = startByBob();
        String detail = detailBody(BOB, id);
        String startedAt = JsonPath.read(detail, "$.startedAt");
        String expiresAt = JsonPath.read(detail, "$.expiresAt");

        get(TURNS, BOB).andExpect(status().isOk())
                .andExpect(jsonPath("$.items", hasSize(1)))
                .andExpect(jsonPath("$.items[0].handoverId").value(id))
                .andExpect(jsonPath("$.items[0].status").value("ASSIGNOR_TURN"))
                .andExpect(jsonPath("$.items[0].space.id").value(s))
                .andExpect(jsonPath("$.items[0].space.name").value("S"))
                .andExpect(jsonPath("$.items[0].group.id").value(g))
                .andExpect(jsonPath("$.items[0].group.name").value("G"))
                .andExpect(jsonPath("$.items[0].assignor.id").value(bob))
                .andExpect(jsonPath("$.items[0].assignor.name").value("밥"))
                .andExpect(jsonPath("$.items[0].assignor.withdrawn").value(false))
                .andExpect(jsonPath("$.items[0].receiver.id").value(carol))
                .andExpect(jsonPath("$.items[0].receiver.name").value("캐럴"))
                .andExpect(jsonPath("$.items[0].receiver.withdrawn").value(false))
                .andExpect(jsonPath("$.items[0].startedAt").value(startedAt))
                .andExpect(jsonPath("$.items[0].expiresAt").value(expiresAt))
                .andExpect(jsonPath("$.nextCursor").value(nullValue()));

        assertNoTurns(CAROL, ALICE, DAVE, MALLORY);
    }

    @Test
    @DisplayName("TURN-02: bob이 서명하면 carol에게만 RECEIVER_TURN 1건")
    void receiverTurn() throws Exception {
        long id = startByBob();
        signOk(BOB, id);

        get(TURNS, CAROL).andExpect(status().isOk())
                .andExpect(jsonPath("$.items[*].handoverId", contains((int) id)))
                .andExpect(jsonPath("$.items[0].status").value("RECEIVER_TURN"));
        assertNoTurns(BOB, ALICE);
    }

    @Test
    @DisplayName("TURN-03: carol까지 서명하면 alice(OWNER)에게만 ADMIN_TURN 1건")
    void adminTurn() throws Exception {
        long id = toAdminTurn();

        get(TURNS, ALICE).andExpect(status().isOk())
                .andExpect(jsonPath("$.items[*].handoverId", contains((int) id)))
                .andExpect(jsonPath("$.items[0].status").value("ADMIN_TURN"));
        assertNoTurns(BOB, CAROL);
    }

    @Test
    @DisplayName("TURN-04: 관리자 차례에 OWNER를 dave로 넘기면 차례도 dave에게 간다 (정책 5.3 제6항)")
    void ownerTransferMovesAdminTurn() throws Exception {
        long id = toAdminTurn();
        post("/api/v1/groups/" + g + "/owner-transfer", ALICE, body("\"userId\":" + dave + "," + REAUTH))
                .andExpect(status().is2xxSuccessful());

        assertNoTurns(ALICE);
        get(TURNS, DAVE).andExpect(status().isOk())
                .andExpect(jsonPath("$.items[*].handoverId", contains((int) id)))
                .andExpect(jsonPath("$.items[0].status").value("ADMIN_TURN"));
    }

    @Test
    @DisplayName("TURN-05: OWNER가 인계자를 겸하면 ASSIGNOR_TURN → (인수자 차례에는 없음) → ADMIN_TURN, 매번 한 건")
    void ownerAsAssignor() throws Exception {
        long s5 = aliceSpace();
        readyDocument(ALICE, s5);
        long id = startOk(ALICE, s5, CAROL);

        get(TURNS, ALICE).andExpect(status().isOk())
                .andExpect(jsonPath("$.items[*].handoverId", contains((int) id)))
                .andExpect(jsonPath("$.items[0].status").value("ASSIGNOR_TURN"));
        signOk(ALICE, id);
        assertNoTurns(ALICE);
        get(TURNS, CAROL).andExpect(status().isOk())
                .andExpect(jsonPath("$.items[*].handoverId", contains((int) id)))
                .andExpect(jsonPath("$.items[0].status").value("RECEIVER_TURN"));
        signOk(CAROL, id);
        get(TURNS, ALICE).andExpect(status().isOk())
                .andExpect(jsonPath("$.items[*].handoverId", contains((int) id)))
                .andExpect(jsonPath("$.items[0].status").value("ADMIN_TURN"));
    }

    @Test
    @DisplayName("TURN-05a: OWNER가 인수자를 겸하면 RECEIVER_TURN 1건 → 서명 뒤 ADMIN_TURN 1건 (정책 5.3 제3항)")
    void ownerAsReceiver() throws Exception {
        readyDocument();
        long id = startOk(BOB, s, ALICE);
        signOk(BOB, id);

        get(TURNS, ALICE).andExpect(status().isOk())
                .andExpect(jsonPath("$.items[*].handoverId", contains((int) id)))
                .andExpect(jsonPath("$.items[0].status").value("RECEIVER_TURN"));
        signOk(ALICE, id);
        get(TURNS, ALICE).andExpect(status().isOk())
                .andExpect(jsonPath("$.items[*].handoverId", contains((int) id)))
                .andExpect(jsonPath("$.items[0].status").value("ADMIN_TURN"));
    }

    @Test
    @DisplayName("TURN-06 ①: 기한 1초 전에는 carol의 차례가 보인다")
    void justBeforeExpiry() throws Exception {
        long id = startByBob();
        signOk(BOB, id);
        clock.advance(EXPIRY.minusSeconds(1));

        assertThat(handoverIds(turns(CAROL))).containsExactly(id);
    }

    @Test
    @DisplayName("TURN-06 ②: 기한 정각(정리 작업 전)에는 carol의 차례가 없다")
    void atExpiry() throws Exception {
        long id = startByBob();
        signOk(BOB, id);
        passExpiry();

        assertNoTurns(CAROL);
    }

    @Test
    @DisplayName("TURN-06 ③: carol이 거부하면 차례가 없다")
    void afterRejection() throws Exception {
        long id = startByBob();
        signOk(BOB, id);
        rejectOk(CAROL, id);

        assertNoTurns(CAROL, BOB, ALICE);
    }

    @Test
    @DisplayName("TURN-06 ④: dave로 긴급 재지정하면 carol의 차례가 없다")
    void afterForcedReassignment() throws Exception {
        long id = startByBob();
        signOk(BOB, id);
        forceReassignTo(dave);

        assertNoTurns(CAROL, DAVE);
    }

    @Test
    @DisplayName("TURN-06 ⑤: 완료되면 alice의 차례가 없다")
    void afterCompletion() throws Exception {
        completeByBob();

        assertNoTurns(ALICE, BOB, CAROL);
    }

    @Test
    @DisplayName("TURN-07: 단계가 다른 alice의 차례 세 건이 인계 id 오름차순으로 중복 없이 나오고 커서로 이어진다")
    void mixedStepsWithCursor() throws Exception {
        long first = toAdminTurn();

        assign(alice, s2, bob);
        readyDocument(BOB, s2);
        long second = startOk(BOB, s2, ALICE);
        signOk(BOB, second);

        long s5 = aliceSpace();
        readyDocument(ALICE, s5);
        long third = startOk(ALICE, s5, DAVE);

        get(TURNS + "?size=2", ALICE).andExpect(status().isOk())
                .andExpect(jsonPath("$.items[*].handoverId", contains((int) first, (int) second)))
                .andExpect(jsonPath("$.items[*].status", contains("ADMIN_TURN", "RECEIVER_TURN")))
                .andExpect(jsonPath("$.nextCursor").value(second));
        get(TURNS + "?size=2&cursor=" + second, ALICE).andExpect(status().isOk())
                .andExpect(jsonPath("$.items[*].handoverId", contains((int) third)))
                .andExpect(jsonPath("$.items[0].status").value("ASSIGNOR_TURN"))
                .andExpect(jsonPath("$.nextCursor").value(nullValue()));
    }

    @Test
    @DisplayName("TURN-08: 두 그룹의 인수자 차례를 함께 보여 준다")
    void acrossGroups() throws Exception {
        long inG = startByBob();
        signOk(BOB, inG);

        long erin = createUser(ERIN, "에린", null);
        long g2 = createGroup(erin, "G2");
        join(g2, erin, carol);
        long t = createSpace(erin, g2, "T");
        assign(erin, t, erin);
        readyDocument(ERIN, t);
        long inG2 = startOk(ERIN, t, CAROL);
        signOk(ERIN, inG2);

        get(TURNS, CAROL).andExpect(status().isOk())
                .andExpect(jsonPath("$.items[*].handoverId", contains((int) inG, (int) inG2)))
                .andExpect(jsonPath("$.items[*].group.id", contains((int) g, (int) g2)))
                .andExpect(jsonPath("$.items[1].space.id").value(t));
    }

    @Test
    @DisplayName("TURN-09: 비로그인 401, 잘못된 size·cursor 400, size=1·100 경계 허용, cursor=0은 첫 페이지(400 아님)")
    void requestValidation() throws Exception {
        get(TURNS, ANON).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
        for (String query : List.of("?size=0", "?size=101", "?size=abc", "?cursor=abc")) {
            get(TURNS + query, ALICE).andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
        }

        Timestamp now = Timestamp.from(clock.instant());
        long a = insertTurn(bob, carol, "ADMIN_TURN", now);
        insertTurn(bob, carol, "ADMIN_TURN", now);
        insertTurn(bob, carol, "ADMIN_TURN", now);

        get(TURNS + "?size=1", ALICE).andExpect(status().isOk())
                .andExpect(jsonPath("$.items", hasSize(1)))
                .andExpect(jsonPath("$.nextCursor").value(a));
        get(TURNS + "?size=100", ALICE).andExpect(status().isOk())
                .andExpect(jsonPath("$.items", hasSize(3)))
                .andExpect(jsonPath("$.nextCursor").value(nullValue()));
        // 커서는 범위를 검사하지 않는다. 오름차순이라 0이면 첫 페이지와 같다 (이슈 #36 오류 코드 절)
        get(TURNS + "?cursor=0", ALICE).andExpect(status().isOk())
                .andExpect(jsonPath("$.items", hasSize(3)));
    }

    // --- 정렬 선택 (#40, DESIGN_REVIEW 6.16) ---

    /** TURN-07과 같은 구성의 alice 차례 세 건을, 시작 사이마다 시계를 1시간씩 옮겨 기한이 서로 다르게 만든다. 시작 순서대로 id */
    private List<Long> threeTurnsApart() throws Exception {
        long first = toAdminTurn();
        clock.advance(Duration.ofHours(1));

        assign(alice, s2, bob);
        readyDocument(BOB, s2);
        long second = startOk(BOB, s2, ALICE);
        signOk(BOB, second);
        clock.advance(Duration.ofHours(1));

        long s5 = aliceSpace();
        readyDocument(ALICE, s5);
        long third = startOk(ALICE, s5, DAVE);
        return List.of(first, second, third);
    }

    private static List<Instant> expiries(String body) {
        List<String> raw = JsonPath.read(body, "$.items[*].expiresAt");
        return raw.stream().map(Instant::parse).toList();
    }

    @Test
    @DisplayName("SORT-21: sort 생략·DEADLINE·빈 값은 기한이 가까운 순(인계 id 오름차순)이고 expiresAt이 엄격히 오름차순")
    void defaultIsDeadline() throws Exception {
        List<Long> ids = threeTurnsApart();

        for (String query : List.of("", "?sort=DEADLINE", "?sort=")) {
            String body = get(TURNS + query, ALICE).andExpect(status().isOk())
                    .andReturn().getResponse().getContentAsString();
            assertThat(handoverIds(body)).as(query).containsExactlyElementsOf(ids);
            List<Instant> expiries = expiries(body);
            assertThat(expiries.get(0)).isBefore(expiries.get(1));
            assertThat(expiries.get(1)).isBefore(expiries.get(2));
        }
    }

    @Test
    @DisplayName("SORT-22: RECENT는 최근 시작 순(인계 id 내림차순)이고 숫자 커서로 이어진다")
    void recentFirst() throws Exception {
        List<Long> ids = threeTurnsApart();

        String first = get(TURNS + "?sort=RECENT&size=2", ALICE).andExpect(status().isOk())
                .andExpect(jsonPath("$.nextCursor").value(ids.get(1)))
                .andReturn().getResponse().getContentAsString();
        assertThat(handoverIds(first)).containsExactly(ids.get(2), ids.get(1));
        List<Instant> expiries = expiries(first);
        assertThat(expiries.get(0)).isAfter(expiries.get(1));

        String second = get(TURNS + "?sort=RECENT&size=2&cursor=" + ids.get(1), ALICE).andExpect(status().isOk())
                .andExpect(jsonPath("$.items[*].handoverId", contains(ids.get(0).intValue())))
                .andExpect(jsonPath("$.nextCursor").value(nullValue()))
                .andReturn().getResponse().getContentAsString();
        assertThat(expiries(second).get(0)).isBefore(expiries.get(1));
    }

    @Test
    @DisplayName("SORT-23: 모르는·소문자 sort는 400, 비로그인 401, RECENT의 cursor=0은 빈 목록, 최댓값 커서는 전부")
    void sortValidation() throws Exception {
        threeTurnsApart();

        for (String query : List.of("?sort=abc", "?sort=recent")) {
            get(TURNS + query, ALICE).andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
        }
        get(TURNS + "?sort=RECENT", ANON).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
        get(TURNS + "?sort=RECENT&cursor=0", ALICE).andExpect(status().isOk())
                .andExpect(jsonPath("$.items", hasSize(0)))
                .andExpect(jsonPath("$.nextCursor").value(nullValue()));
        get(TURNS + "?sort=RECENT&cursor=9223372036854775807", ALICE).andExpect(status().isOk())
                .andExpect(jsonPath("$.items", hasSize(3)));
    }

    // --- SQL 실행 수 (NFR-04) ---

    /** 새 스페이스(담당자 = 인계자)와 그 스페이스의 진행 중 인계 행을 그룹 G에 DB로 바로 넣는다. 인계 id */
    private long insertTurn(long assignor, long receiver, String status, Timestamp now) {
        return insertTurn(g, assignor, receiver, status, now);
    }

    private long insertTurn(long groupId, long assignor, long receiver, String status, Timestamp now) {
        Long spaceId = jdbcTemplate.queryForObject("""
                INSERT INTO space (group_id, name, assignee_id, created_at, updated_at)
                VALUES (?, 'Q', ?, ?, ?) RETURNING id""", Long.class, groupId, assignor, now, now);
        return jdbcTemplate.queryForObject("""
                INSERT INTO handover (space_id, group_id, assignor_id, receiver_id, ongoing_receiver_id, status,
                                      snapshot, started_at, expires_at, created_at, updated_at)
                VALUES (?, ?, ?, ?, ?, ?, '{}'::jsonb, ?, ?, ?, ?) RETURNING id""", Long.class, spaceId, groupId,
                assignor, receiver, receiver, status, now, Timestamp.from(now.toInstant().plus(EXPIRY)), now, now);
    }

    /** alice가 OWNER이고 bob·carol·dave가 멤버인 그룹 */
    private long groupWithMembers(String name) {
        long id = createGroup(alice, name);
        join(id, alice, bob);
        join(id, alice, carol);
        join(id, alice, dave);
        return id;
    }

    /** alice의 차례 하나. {@code i}에 따라 단계·그룹·상대를 바꾼다 */
    private void insertAliceTurn(List<Long> groups, int i, Timestamp now) {
        long groupId = groups.get(i % groups.size());
        long other = i % 2 == 0 ? carol : dave;
        switch (i % 3) {
            case 0 -> insertTurn(groupId, bob, other, "ADMIN_TURN", now);
            case 1 -> insertTurn(groupId, other, alice, "RECEIVER_TURN", now);
            default -> insertTurn(groupId, alice, other, "ASSIGNOR_TURN", now);
        }
    }

    private int measure(int expectedItems) throws Exception {
        queryCounter.reset();
        get(TURNS + "?size=50", ALICE).andExpect(status().isOk())
                .andExpect(jsonPath("$.items", hasSize(expectedItems)));
        return queryCounter.count();
    }

    /** 1차 캐시가 행마다 반복되는 조회를 가리지 않도록 그룹·당사자·단계를 섞는다. 적은 쪽도 세 단계를 하나씩 둔다. */
    @Test
    @DisplayName("TURN-10: alice의 차례가 3건일 때와 30건일 때(그룹·단계 섞음) 조회의 SQL 실행 수가 같다")
    void constantQueries() throws Exception {
        Timestamp now = Timestamp.from(clock.instant());
        List<Long> groups = List.of(g, groupWithMembers("H1"), groupWithMembers("H2"), groupWithMembers("H3"));
        for (int i = 0; i < 3; i++) {
            insertAliceTurn(groups, i, now);
        }
        get(TURNS, ALICE).andExpect(status().isOk());
        int small = measure(3);

        for (int i = 3; i < 30; i++) {
            insertAliceTurn(groups, i, now);
        }
        int large = measure(30);

        assertThat(small).isPositive();
        assertThat(large).isEqualTo(small);
    }
}
