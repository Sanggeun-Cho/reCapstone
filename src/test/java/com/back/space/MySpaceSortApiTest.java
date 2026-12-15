package com.back.space;

import static com.back.support.CursorPages.INVALID_INPUT_DETAIL;
import static com.back.support.CursorPages.flatten;
import static com.back.support.CursorPages.token;
import static com.back.support.CursorPages.walk;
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
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * 내 스페이스 정렬 선택 (#40, DESIGN_REVIEW 6.16). 대시보드·프로필이 {@code sort}(RECENT 기본 / NAME / DEADLINE)를 받고,
 * 프로필은 불투명 문자열 커서로 이어 읽는다. 픽스처 S(bob 담당)는 이름을 바꿔 쓰고, S2(담당자 없음)는 bob의 것이 아니라 나오지 않는다.
 */
class MySpaceSortApiTest extends HandoverTestSupport {

    private static final String DASHBOARD = "/api/v1/users/me/dashboard/spaces";
    private static final String PROFILE = "/api/v1/users/me/spaces";

    @Autowired
    private QueryCounter queryCounter;

    // --- 도우미 ---

    private long bobSpace(long groupId, String name) {
        long id = createSpace(alice, groupId, name);
        assign(alice, id, bob);
        return id;
    }

    private void rename(long spaceId, String name) throws Exception {
        patch("/api/v1/spaces/" + spaceId, ALICE, body("\"name\":\"" + name + "\"")).andExpect(status().isOk());
    }

    private String ok(String url, String email) throws Exception {
        return get(url, email).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
    }

    private static List<Long> ids(String body, String path) {
        List<Number> raw = JsonPath.read(body, path);
        return raw.stream().map(Number::longValue).toList();
    }

    private static List<String> names(String body, String path) {
        return JsonPath.read(body, path);
    }

    /** 프로필을 {@code query}로 끝까지 읽는다. 페이지별 스페이스 id */
    private List<List<Long>> walkProfile(String query, String email) throws Exception {
        List<List<Number>> pages = walk(cursor -> ok(PROFILE + "?" + query
                + (cursor == null ? "" : "&cursor=" + cursor), email), "$.items[*].id");
        return pages.stream().map(p -> p.stream().map(Number::longValue).toList()).toList();
    }

    private void expectInvalid(String url) throws Exception {
        get(url, BOB).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT"))
                .andExpect(jsonPath("$.detail").value(INVALID_INPUT_DETAIL));
    }

    /** bob이 담당자인 스페이스에 문서를 갖추고 carol에게 인계를 시작한다. */
    private long startToCarol(long spaceId) throws Exception {
        readyDocument(BOB, spaceId);
        return startOk(BOB, spaceId, CAROL);
    }

    // --- 기본값 ---

    @Test
    @DisplayName("SORT-01: sort 생략·RECENT·빈 값은 같은 id 내림차순, 생략과 RECENT의 커서는 서로 이어지고 cursor=는 첫 페이지")
    void defaultIsRecent() throws Exception {
        long b1 = bobSpace(g, "B1");
        long b2 = bobSpace(g, "B2");
        List<Long> desc = List.of(b2, b1, s);

        for (String query : List.of("", "?sort=RECENT", "?sort=")) {
            assertThat(ids(ok(DASHBOARD + query, BOB), "$.content[*].id")).as(query).containsExactlyElementsOf(desc);
            assertThat(ids(ok(PROFILE + query, BOB), "$.items[*].id")).as(query).containsExactlyElementsOf(desc);
        }

        String omitted = ok(PROFILE + "?size=1", BOB);
        String fromOmitted = JsonPath.read(omitted, "$.nextCursor");
        assertThat(ids(ok(PROFILE + "?sort=RECENT&size=1&cursor=" + fromOmitted, BOB), "$.items[*].id"))
                .containsExactly(b1);

        String recent = ok(PROFILE + "?sort=RECENT&size=1", BOB);
        String fromRecent = JsonPath.read(recent, "$.nextCursor");
        assertThat(ids(ok(PROFILE + "?size=1&cursor=" + fromRecent, BOB), "$.items[*].id")).containsExactly(b1);

        assertThat(ids(ok(PROFILE + "?cursor=", BOB), "$.items[*].id")).containsExactlyElementsOf(desc);
    }

    // --- 이름 순 ---

    /**
     * S를 `나`로 바꾸고 `b`, `가`(G), `a`(G2), `A`(G) 순서로 만든다. 소문자 `a`의 id가 더 작아, 대소문자를 구분하는 정렬(`A`가
     * 먼저)과 대소문자를 무시하고 id 오름차순으로 가르는 정렬(`a`가 먼저)이 다르게 나온다.
     */
    private void nameFixture() throws Exception {
        rename(s, "나");
        bobSpace(g, "b");
        bobSpace(g, "가");
        long g2 = createGroup(alice, "G2");
        join(g2, alice, bob);
        bobSpace(g2, "a");
        bobSpace(g, "A");
    }

    @Test
    @DisplayName("SORT-02: 대시보드 NAME은 영문 대소문자를 무시하고 동점은 id 오름차순, 그룹이 달라도 함께 정렬")
    void dashboardByName() throws Exception {
        nameFixture();

        assertThat(names(ok(DASHBOARD + "?sort=NAME", BOB), "$.content[*].name"))
                .containsExactly("a", "A", "b", "가", "나");
    }

    @Test
    @DisplayName("SORT-03: 프로필 NAME size=1로 끝까지 읽으면 대소문자 동점이 페이지 경계에 걸려도 중복·누락 없다")
    void profileByNameAcrossTies() throws Exception {
        nameFixture();

        List<List<String>> pages = walk(cursor -> ok(PROFILE + "?sort=NAME&size=1"
                + (cursor == null ? "" : "&cursor=" + cursor), BOB), "$.items[*].name");
        assertThat(pages).allSatisfy(page -> assertThat(page).hasSize(1));
        assertThat(flatten(pages)).containsExactly("a", "A", "b", "가", "나");
    }

    // --- 기한 순 ---

    private long s2p;
    private long s3p;
    private long s4;
    private long s5;

    /**
     * S1(=S, 인계 없음), S2'(t0 시작), S3'(t0+1일 시작), S4(인계 없음), S5(t0 시작, S2'와 기한 같음). 모두 bob 담당, 인수자 carol.
     * 시계는 t0+1일에 멈춘다.
     */
    private void deadlineFixture() throws Exception {
        s2p = bobSpace(g, "S2'");
        s3p = bobSpace(g, "S3'");
        s4 = bobSpace(g, "S4");
        s5 = bobSpace(g, "S5");
        startToCarol(s2p);
        startToCarol(s5);
        clock.advance(Duration.ofDays(1));
        startToCarol(s3p);
    }

    @Test
    @DisplayName("SORT-04: DEADLINE은 진행 중 인계의 기한 순(동점은 id 내림차순), 인계 없는 스페이스는 뒤에 최근 순")
    void dashboardByDeadline() throws Exception {
        deadlineFixture();

        assertThat(ids(ok(DASHBOARD + "?sort=DEADLINE", BOB), "$.content[*].id"))
                .containsExactly(s5, s2p, s3p, s4, s);
        assertThat(ids(ok(DASHBOARD + "?sort=DEADLINE", CAROL), "$.content[*].id"))
                .containsExactly(s5, s2p, s3p);
    }

    @Test
    @DisplayName("SORT-05: 프로필 DEADLINE size=1로 끝까지 읽으면 기한 동점·기한 있음→없음 경계에서도 중복·누락 없다")
    void profileByDeadlineAcrossBoundaries() throws Exception {
        deadlineFixture();

        List<List<Long>> pages = walkProfile("sort=DEADLINE&size=1", BOB);
        assertThat(pages).allSatisfy(page -> assertThat(page).hasSize(1));
        assertThat(flatten(pages)).containsExactly(s5, s2p, s3p, s4, s);
    }

    @Test
    @DisplayName("SORT-06: 기한 정각(정리 작업 전)에 만료된 인계는 '인계 없음' 쪽으로 가고 ongoingHandover는 null")
    void expiredHandoverMovesToNoDeadline() throws Exception {
        deadlineFixture();
        clock.advance(EXPIRY.minus(Duration.ofDays(1)));

        String body = ok(DASHBOARD + "?sort=DEADLINE", BOB);
        assertThat(ids(body, "$.content[*].id")).containsExactly(s3p, s5, s4, s2p, s);
        assertThat((Object) JsonPath.read(body, "$.content[0].ongoingHandover.id")).isNotNull();
        assertThat((Object) JsonPath.read(body, "$.content[1].ongoingHandover")).isNull();
        assertThat((Object) JsonPath.read(body, "$.content[3].ongoingHandover")).isNull();
    }

    // --- 대시보드 페이지 ---

    @Test
    @DisplayName("SORT-07: 8개를 NAME으로 보면 2페이지에 이름 순 8번째 1개, totalElements=8, totalPages=2, size=7")
    void dashboardNamePaging() throws Exception {
        // 이름 순 8번째(h)가 가장 최근에 만든 것이 되게 해, 기본 정렬(최근 순)의 2페이지와 다르게 둔다
        rename(s, "d");
        for (String name : List.of("c", "f", "a", "g", "b", "e", "h")) {
            bobSpace(g, name);
        }

        get(DASHBOARD + "?sort=NAME&page=2", BOB).andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].name", contains("h")))
                .andExpect(jsonPath("$.totalElements").value(8))
                .andExpect(jsonPath("$.totalPages").value(2))
                .andExpect(jsonPath("$.size").value(7));
    }

    // --- 잘못된 요청 ---

    @Test
    @DisplayName("SORT-08: 모르는 sort·소문자 sort는 400 INVALID_INPUT, 비로그인은 401")
    void invalidSort() throws Exception {
        for (String url : List.of(DASHBOARD + "?sort=abc", DASHBOARD + "?sort=name", PROFILE + "?sort=abc",
                PROFILE + "?sort=name")) {
            expectInvalid(url);
        }
        get(DASHBOARD + "?sort=NAME", ANON).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
        get(PROFILE + "?sort=NAME", ANON).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
    }

    @Test
    @DisplayName("SORT-09: 형식이 틀린 커서는 모두 400 INVALID_INPUT(500 없음), detail은 공통 문구")
    void malformedCursors() throws Exception {
        bobSpace(g, "B1");
        bobSpace(g, "B2");
        String c = JsonPath.read(ok(PROFILE + "?sort=NAME&size=1", BOB), "$.nextCursor");
        // 28바이트 JSON이라 패딩을 붙이면 '=='로 끝나는, 디코딩은 되는 값이다
        String padded = Base64.getUrlEncoder().encodeToString(
                "{\"v\":1,\"s\":\"RECENT\",\"id\":10}".getBytes(StandardCharsets.UTF_8));
        // 앞에 공백을 넣어도 JSON으로는 정상이라, 길이 상한(512자)에만 걸린다
        String tooLong = token(" ".repeat(358) + "{\"v\":1,\"s\":\"RECENT\",\"id\":1}");

        List<String> queries = List.of(
                "sort=RECENT&cursor=" + c,                                                          // ① 정렬 섞음
                "cursor=%%%",                                                                       // ② base64url 아님
                "cursor=" + padded,                                                                 // ③ 패딩
                "cursor=" + token("abc"),                                                           // ④ JSON 아님
                "cursor=" + token("null"),                                                          // ⑤
                "cursor=" + token("[]"),                                                            // ⑥
                "cursor=" + token("{\"v\":1,\"s\":\"RECENT\",\"id\":1} 1"),                         // ⑦ 뒤에 토큰
                "cursor=" + token("{\"v\":2,\"s\":\"RECENT\",\"id\":1}"),                           // ⑧
                "sort=NAME&cursor=" + token("{\"v\":1,\"s\":\"NAME\",\"id\":1}"),                   // ⑨ name 없음
                "sort=NAME&cursor=" + token("{\"v\":1,\"s\":\"NAME\",\"id\":1,\"name\":\"\"}"),     // ⑩
                "sort=NAME&cursor=" + token("{\"v\":1,\"s\":\"NAME\",\"id\":1,\"name\":\"" + "가".repeat(51) + "\"}"), // ⑪
                "sort=NAME&cursor=" + token("{\"v\":1,\"s\":\"NAME\",\"id\":1,\"name\":\"a\\u0000b\"}"), // ⑫
                "sort=NAME&cursor=" + token("{\"v\":1,\"s\":\"NAME\",\"id\":1,\"name\":\"a\\u001fb\"}"), // ⑬
                "sort=NAME&cursor=" + token("{\"v\":1,\"s\":\"NAME\",\"id\":1,\"name\":123}"),      // ⑭
                "sort=DEADLINE&cursor=" + token("{\"v\":1,\"s\":\"DEADLINE\",\"id\":1}"),           // ⑮ exp 키 없음
                "sort=DEADLINE&cursor=" + token("{\"v\":1,\"s\":\"DEADLINE\",\"id\":1,\"exp\":\"abc\"}"), // ⑯
                "sort=DEADLINE&cursor=" + token("{\"v\":1,\"s\":\"DEADLINE\",\"id\":1,\"exp\":\"2026-12-24T12:00:00+09:00\"}"), // ⑰
                "sort=DEADLINE&cursor=" + token("{\"v\":1,\"s\":\"DEADLINE\",\"id\":1,\"exp\":\"+300000-01-01T00:00:00Z\"}"), // ⑱
                "sort=DEADLINE&cursor=" + token("{\"v\":1,\"s\":\"DEADLINE\",\"id\":1,\"exp\":\"-5000-01-01T00:00:00Z\"}"), // ⑲
                "sort=RECENT&cursor=" + token("{\"v\":1,\"s\":\"RECENT\",\"id\":\"1\"}"),           // ⑳
                "sort=RECENT&cursor=" + token("{\"v\":1,\"s\":\"RECENT\",\"id\":1.5}"),             // ㉑
                "sort=RECENT&cursor=" + token("{\"v\":1,\"s\":\"RECENT\",\"id\":9223372036854775808}"), // ㉒
                "sort=RECENT&cursor=" + token("{\"v\":1,\"s\":\"RECENT\",\"id\":1,\"name\":\"가\"}"), // ㉓ 다른 정렬의 키
                "sort=RECENT&cursor=" + token("{\"v\":1,\"s\":\"RECENT\",\"id\":1,\"x\":1}"),       // ㉔ 모르는 키
                "cursor=" + tooLong,                                                                // ㉕ 512자 초과
                "cursor=5",                                                                         // ㉖ 예전 숫자 커서
                "cursor=0");                                                                        // ㉗
        for (String query : queries) {
            expectInvalid(PROFILE + "?" + query);
        }
    }

    @Test
    @DisplayName("SORT-10: 직접 만든 커서도 결과는 언제나 본인 목록 안이고, 허용 범위 안의 값은 범위를 검사하지 않는다")
    void forgedCursorsStayWithinMine() throws Exception {
        rename(s, "가");
        long na = bobSpace(g, "나");
        long da = bobSpace(g, "다");
        long g3 = createGroup(alice, "G3");
        join(g3, alice, dave);
        long nana = createSpace(alice, g3, "나나");
        assign(alice, nana, dave);
        startToCarol(na);

        String byOthersName = token("{\"v\":1,\"s\":\"NAME\",\"id\":" + nana + ",\"name\":\"나나\"}");
        assertThat(ids(ok(PROFILE + "?sort=NAME&cursor=" + byOthersName, BOB), "$.items[*].id")).containsExactly(da);

        String maxId = token("{\"v\":1,\"s\":\"RECENT\",\"id\":9223372036854775807}");
        assertThat(ids(ok(PROFILE + "?sort=RECENT&cursor=" + maxId, BOB), "$.items[*].id"))
                .containsExactly(da, na, s);
        assertThat(ids(ok(PROFILE + "?sort=NAME", CAROL), "$.items[*].id")).containsExactly(na);

        String zeroNoExp = token("{\"v\":1,\"s\":\"DEADLINE\",\"id\":0,\"exp\":null}");
        get(PROFILE + "?sort=DEADLINE&cursor=" + zeroNoExp, BOB).andExpect(status().isOk())
                .andExpect(jsonPath("$.items", hasSize(0)))
                .andExpect(jsonPath("$.nextCursor").value(nullValue()));

        // 진행 중 인계가 있는 `나`가 먼저, 인계 없는 것은 뒤에 최근 순
        String earliest = token("{\"v\":1,\"s\":\"DEADLINE\",\"id\":1,\"exp\":\"0001-01-01T00:00:00Z\"}");
        assertThat(ids(ok(PROFILE + "?sort=DEADLINE&cursor=" + earliest, BOB), "$.items[*].id"))
                .containsExactly(na, da, s);
        String latest = token("{\"v\":1,\"s\":\"DEADLINE\",\"id\":1,\"exp\":\"9999-12-31T23:59:59Z\"}");
        assertThat(ids(ok(PROFILE + "?sort=DEADLINE&cursor=" + latest, BOB), "$.items[*].id"))
                .containsExactly(da, s);
    }

    @Test
    @DisplayName("SORT-11: 받은 NAME 커서의 항목 이름이 바뀌어도 커서 값 기준으로 이어 읽고 오류가 나지 않는다")
    void continuesAfterRename() throws Exception {
        rename(s, "가");
        long na = bobSpace(g, "나");
        bobSpace(g, "다");

        String first = ok(PROFILE + "?sort=NAME&size=1", BOB);
        assertThat(names(first, "$.items[*].name")).containsExactly("가");
        String c = JsonPath.read(first, "$.nextCursor");
        rename(s, "라");

        assertThat(ids(ok(PROFILE + "?sort=NAME&size=1&cursor=" + c, BOB), "$.items[*].id")).containsExactly(na);
    }

    // --- SQL 실행 수 (NFR-04) ---

    private void insertSpace(long groupId, String name, long assignee, Long receiver) {
        Timestamp now = Timestamp.from(clock.instant());
        Long spaceId = jdbcTemplate.queryForObject("""
                INSERT INTO space (group_id, name, assignee_id, created_at, updated_at)
                VALUES (?, ?, ?, ?, ?) RETURNING id""", Long.class, groupId, name, assignee, now, now);
        if (receiver != null) {
            insertOngoing(spaceId, groupId, assignee, receiver);
        }
    }

    private void insertOngoing(long spaceId, long groupId, long assignor, long receiver) {
        Timestamp now = Timestamp.from(clock.instant());
        jdbcTemplate.update("""
                INSERT INTO handover (space_id, group_id, assignor_id, receiver_id, ongoing_receiver_id, status,
                                      snapshot, started_at, expires_at, created_at, updated_at)
                VALUES (?, ?, ?, ?, ?, 'ASSIGNOR_TURN', '{}'::jsonb, ?, ?, ?, ?)""", spaceId, groupId, assignor,
                receiver, receiver, now, Timestamp.from(clock.instant().plus(EXPIRY)), now, now);
    }

    private long groupWithMembers(String name) {
        long id = createGroup(alice, name);
        join(id, alice, bob);
        join(id, alice, carol);
        join(id, alice, dave);
        return id;
    }

    private record Measured(int queries, String body) {
    }

    private Measured measure(String url, int expectedItems, String itemsPath) throws Exception {
        get(url, BOB).andExpect(status().isOk());
        queryCounter.reset();
        String body = get(url, BOB).andExpect(status().isOk()).andExpect(jsonPath(itemsPath, hasSize(expectedItems)))
                .andReturn().getResponse().getContentAsString();
        return new Measured(queryCounter.count(), body);
    }

    @Test
    @DisplayName("SORT-12: NAME·DEADLINE 정렬도 2개일 때와 30개일 때 SQL 실행 수가 같고 RECENT와 같다")
    void constantQueriesPerSort() throws Exception {
        insertOngoing(s, g, bob, carol);
        insertSpace(g, "Q00", dave, bob);
        List<String> sorts = List.of("RECENT", "NAME", "DEADLINE");
        int[][] small = new int[sorts.size()][2];
        for (int i = 0; i < sorts.size(); i++) {
            small[i][0] = measure(DASHBOARD + "?page=1&sort=" + sorts.get(i), 2, "$.content").queries();
            small[i][1] = measure(PROFILE + "?size=50&sort=" + sorts.get(i), 2, "$.items").queries();
        }

        // 이름이 만든 순서와 반대로 가게 넣어, 정렬이 실제로 적용되는지도 본다
        List<Long> groups = List.of(g, groupWithMembers("H1"), groupWithMembers("H2"), groupWithMembers("H3"));
        for (int i = 2; i < 30; i++) {
            long groupId = groups.get(i % groups.size());
            String name = String.format("Q%02d", 99 - i);
            switch (i % 3) {
                case 0 -> insertSpace(groupId, name, bob, null);
                case 1 -> insertSpace(groupId, name, bob, i % 2 == 0 ? carol : dave);
                default -> insertSpace(groupId, name, i % 2 == 0 ? carol : dave, bob);
            }
        }
        for (int i = 0; i < sorts.size(); i++) {
            Measured dashboard = measure(DASHBOARD + "?page=1&sort=" + sorts.get(i), 7, "$.content");
            Measured profile = measure(PROFILE + "?size=50&sort=" + sorts.get(i), 30, "$.items");
            assertThat(small[i][0]).as(sorts.get(i)).isPositive();
            assertThat(small[i][1]).as(sorts.get(i)).isPositive();
            assertThat(dashboard.queries()).as(sorts.get(i)).isEqualTo(small[i][0]).isEqualTo(small[0][0]);
            assertThat(profile.queries()).as(sorts.get(i)).isEqualTo(small[i][1]).isEqualTo(small[0][1]);
            if (sorts.get(i).equals("NAME")) {
                List<String> profileNames = names(profile.body(), "$.items[*].name");
                assertThat(profileNames).isSortedAccordingTo(
                        Comparator.comparing((String n) -> n.toLowerCase(Locale.ROOT)));
            }
        }
    }

}
