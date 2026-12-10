package com.back.space;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.back.auth.api.AuthDto;
import com.back.group.api.GroupDto;
import com.back.support.HandoverTestSupport;
import com.back.support.QueryCounter;
import com.jayway.jsonpath.JsonPath;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * 내 스페이스 목록 (S7-a, #36). 대시보드는 페이지 번호(7개 고정), 프로필은 커서. 대상은 본인이 담당자이거나 진행 중 인계의
 * 인수자인 스페이스다 (정책 4.3 제1항·제4항·제6항).
 */
class MySpaceApiTest extends HandoverTestSupport {

    private static final String DASHBOARD = "/api/v1/users/me/dashboard/spaces";
    private static final String PROFILE = "/api/v1/users/me/spaces";

    @Autowired
    private QueryCounter queryCounter;

    private String dashboard(String email) throws Exception {
        return get(DASHBOARD, email).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
    }

    private static List<Long> ids(String body, String path) {
        List<Number> raw = JsonPath.read(body, path);
        return raw.stream().map(Number::longValue).toList();
    }

    private static List<Long> contentIds(String body) {
        return ids(body, "$.content[*].id");
    }

    /** bob이 담당자인 스페이스를 {@code count}개 더 만든다. 만든 순서대로 id */
    private List<Long> bobSpaces(int count) {
        List<Long> created = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            long id = createSpace(alice, g, "B" + i);
            assign(alice, id, bob);
            created.add(id);
        }
        return created;
    }

    // --- 대시보드 ---

    @Test
    @DisplayName("SPC-04: bob은 S2, S(id 내림차순)를 ASSIGNEE로, carol은 S를 RECEIVER로 본다. 크기 7, 진행 중 인계 정보 포함")
    void dashboardAssigneeAndReceiver() throws Exception {
        assign(alice, s2, bob);
        long handoverId = startByBob();
        String expiresAt = JsonPath.read(detailBody(BOB, handoverId), "$.expiresAt");

        get(DASHBOARD, BOB).andExpect(status().isOk())
                .andExpect(jsonPath("$.page").value(1))
                .andExpect(jsonPath("$.size").value(7))
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.totalPages").value(1))
                .andExpect(jsonPath("$.content[*].id", contains((int) s2, (int) s)))
                .andExpect(jsonPath("$.content[0].myRole").value("ASSIGNEE"))
                .andExpect(jsonPath("$.content[0].ongoingHandover").value(nullValue()))
                .andExpect(jsonPath("$.content[1].myRole").value("ASSIGNEE"))
                .andExpect(jsonPath("$.content[1].name").value("S"))
                .andExpect(jsonPath("$.content[1].ongoingHandover.id").value(handoverId))
                .andExpect(jsonPath("$.content[1].ongoingHandover.status").value("ASSIGNOR_TURN"))
                .andExpect(jsonPath("$.content[1].ongoingHandover.expiresAt").value(expiresAt));

        get(DASHBOARD, CAROL).andExpect(status().isOk())
                .andExpect(jsonPath("$.page").value(1))
                .andExpect(jsonPath("$.size").value(7))
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.totalPages").value(1))
                .andExpect(jsonPath("$.content", hasSize(1)))
                .andExpect(jsonPath("$.content[0].id").value(s))
                .andExpect(jsonPath("$.content[0].myRole").value("RECEIVER"))
                .andExpect(jsonPath("$.content[0].assignee.id").value(bob))
                .andExpect(jsonPath("$.content[0].assignee.name").value("밥"))
                .andExpect(jsonPath("$.content[0].group.id").value(g))
                .andExpect(jsonPath("$.content[0].group.name").value("G"))
                .andExpect(jsonPath("$.content[0].ongoingHandover.id").value(handoverId));
    }

    @Test
    @DisplayName("SPC-04a: OWNER·무관한 멤버·그룹 밖 사용자는 빈 목록. 삭제한 그룹(보관 중)과 삭제한 스페이스는 bob에게도 나오지 않는다")
    void dashboardExclusions() throws Exception {
        assign(alice, s2, bob);
        startByBob();
        long g2 = createGroup(alice, "G2");
        join(g2, alice, bob);
        long s3 = createSpace(alice, g2, "S3");
        assign(alice, s3, bob);
        as(alice, () -> {
            groupService.delete(alice, g2, new GroupDto.DeleteReq("G2", new AuthDto.ReauthReq(PASSWORD, null)));
            return null;
        });
        long s4 = createSpace(alice, g, "S4");
        assign(alice, s4, bob);
        jdbcTemplate.update("UPDATE space SET deleted_at = now() WHERE id = ?", s4);

        for (String email : List.of(ALICE, DAVE, MALLORY)) {
            get(DASHBOARD, email).andExpect(status().isOk())
                    .andExpect(jsonPath("$.content", hasSize(0)))
                    .andExpect(jsonPath("$.totalElements").value(0));
        }
        String bobBody = dashboard(BOB);
        assertThat(contentIds(bobBody)).containsExactly(s2, s);
        assertThat((Integer) JsonPath.read(bobBody, "$.totalElements")).isEqualTo(2);
    }

    @Test
    @DisplayName("SPC-04b ①: 기한 1초 전에는 carol에게 S(RECEIVER)가 보이고 bob의 S에 진행 중 인계가 있다")
    void justBeforeExpiry() throws Exception {
        startByBob();
        clock.advance(EXPIRY.minusSeconds(1));

        get(DASHBOARD, CAROL).andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].id", contains((int) s)))
                .andExpect(jsonPath("$.content[0].myRole").value("RECEIVER"));
        get(DASHBOARD, BOB).andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].ongoingHandover").exists());
    }

    @Test
    @DisplayName("SPC-04b ②: 기한 정각(정리 작업 전)이면 carol에게 S가 없고 bob의 S는 진행 중 인계가 null")
    void atExpiry() throws Exception {
        startByBob();
        passExpiry();

        get(DASHBOARD, CAROL).andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(0)))
                .andExpect(jsonPath("$.totalElements").value(0));
        get(DASHBOARD, BOB).andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].id", contains((int) s)))
                .andExpect(jsonPath("$.content[0].ongoingHandover").value(nullValue()));
    }

    @Test
    @DisplayName("SPC-04b ③: 거부로 취소되면 carol에게 S가 없고 bob의 S는 진행 중 인계가 null")
    void afterRejection() throws Exception {
        long id = startByBob();
        rejectOk(BOB, id);

        assertThat(contentIds(dashboard(CAROL))).isEmpty();
        get(DASHBOARD, BOB).andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].id", contains((int) s)))
                .andExpect(jsonPath("$.content[0].ongoingHandover").value(nullValue()));
    }

    @Test
    @DisplayName("SPC-04b ④: 완료되면 carol에게 S가 ASSIGNEE로 보이고 bob에게서는 사라진다")
    void afterCompletion() throws Exception {
        completeByBob();

        get(DASHBOARD, CAROL).andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].id", contains((int) s)))
                .andExpect(jsonPath("$.content[0].myRole").value("ASSIGNEE"))
                .andExpect(jsonPath("$.content[0].ongoingHandover").value(nullValue()));
        assertThat(contentIds(dashboard(BOB))).isEmpty();
    }

    @Test
    @DisplayName("SPC-04b ⑤: dave로 긴급 재지정하면 bob·carol에게서 S가 사라지고 dave에게 ASSIGNEE로 보인다")
    void afterForcedReassignment() throws Exception {
        startByBob();
        forceReassignTo(dave);

        assertThat(contentIds(dashboard(BOB))).isEmpty();
        assertThat(contentIds(dashboard(CAROL))).isEmpty();
        get(DASHBOARD, DAVE).andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].id", contains((int) s)))
                .andExpect(jsonPath("$.content[0].myRole").value("ASSIGNEE"))
                .andExpect(jsonPath("$.content[0].ongoingHandover").value(nullValue()));
    }

    @Test
    @DisplayName("SPC-04b ⑥: 대상 없이(공석) 긴급 재지정하면 bob·carol·dave 누구에게도 S가 없다")
    void afterForcedVacancy() throws Exception {
        startByBob();
        forceReassignTo(null);

        for (String email : List.of(BOB, CAROL, DAVE)) {
            assertThat(contentIds(dashboard(email))).as(email).isEmpty();
        }
    }

    @Test
    @DisplayName("SPC-04c: 8개면 1페이지 7개(id 내림차순), 2페이지 1개. size를 붙여도 7개")
    void dashboardPaging() throws Exception {
        List<Long> all = new ArrayList<>(bobSpaces(7));
        all.add(s);
        List<Long> desc = all.stream().sorted((a, b) -> Long.compare(b, a)).toList();

        String first = get(DASHBOARD + "?page=1", BOB).andExpect(status().isOk())
                .andExpect(jsonPath("$.size").value(7))
                .andExpect(jsonPath("$.totalElements").value(8))
                .andExpect(jsonPath("$.totalPages").value(2))
                .andReturn().getResponse().getContentAsString();
        assertThat(contentIds(first)).containsExactlyElementsOf(desc.subList(0, 7));

        String second = get(DASHBOARD + "?page=2", BOB).andExpect(status().isOk())
                .andExpect(jsonPath("$.page").value(2))
                .andExpect(jsonPath("$.totalElements").value(8))
                .andExpect(jsonPath("$.totalPages").value(2))
                .andReturn().getResponse().getContentAsString();
        assertThat(contentIds(second)).containsExactly(desc.get(7));

        get(DASHBOARD + "?page=1&size=100", BOB).andExpect(status().isOk())
                .andExpect(jsonPath("$.size").value(7))
                .andExpect(jsonPath("$.content", hasSize(7)));
    }

    @Test
    @DisplayName("SPC-05: 관계된 스페이스가 없으면 content=[], totalElements=0, totalPages=0, page=1")
    void emptyDashboard() throws Exception {
        get(DASHBOARD, DAVE).andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(0)))
                .andExpect(jsonPath("$.totalElements").value(0))
                .andExpect(jsonPath("$.totalPages").value(0))
                .andExpect(jsonPath("$.page").value(1));
    }

    @Test
    @DisplayName("SPC-06: 범위 밖 페이지는 보정하지 않고 빈 목록과 요청한 page를 돌려준다")
    void pageOutOfRange() throws Exception {
        bobSpaces(7);

        get(DASHBOARD + "?page=3", BOB).andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(0)))
                .andExpect(jsonPath("$.page").value(3))
                .andExpect(jsonPath("$.totalPages").value(2));
    }

    // --- 프로필 ---

    @Test
    @DisplayName("SPC-07: 프로필 목록은 불투명 문자열 커서로 이어 읽는다(id 내림차순). carol은 인수자인 S를 RECEIVER로 본다")
    void profileCursor() throws Exception {
        assign(alice, s2, bob);
        long s3 = otherSpaceOfBob();
        long handoverId = startByBob();

        String first = get(PROFILE + "?size=2", BOB).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertThat(ids(first, "$.items[*].id")).containsExactly(s3, s2);
        // 커서는 불투명 문자열이다. 화면은 해석하지 않고 그대로 넘긴다 (DESIGN_REVIEW 6.16)
        Object cursor = JsonPath.read(first, "$.nextCursor");
        assertThat(cursor).isInstanceOf(String.class);

        get(PROFILE + "?size=2&cursor=" + cursor, BOB).andExpect(status().isOk())
                .andExpect(jsonPath("$.items[*].id", contains((int) s)))
                .andExpect(jsonPath("$.items[0].myRole").value("ASSIGNEE"))
                .andExpect(jsonPath("$.items[0].ongoingHandover.id").value(handoverId))
                .andExpect(jsonPath("$.nextCursor").value(nullValue()));

        get(PROFILE, CAROL).andExpect(status().isOk())
                .andExpect(jsonPath("$.items[*].id", contains((int) s)))
                .andExpect(jsonPath("$.items[0].myRole").value("RECEIVER"))
                .andExpect(jsonPath("$.items[0].assignee.id").value(bob))
                .andExpect(jsonPath("$.items[0].group.id").value(g))
                .andExpect(jsonPath("$.items[0].ongoingHandover.status").value("ASSIGNOR_TURN"))
                .andExpect(jsonPath("$.nextCursor").value(nullValue()));
    }

    @Test
    @DisplayName("SPC-07a: 비로그인은 401, 잘못된 page·size·cursor는 400 INVALID_INPUT")
    void invalidRequests() throws Exception {
        get(DASHBOARD, ANON).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
        get(PROFILE, ANON).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));

        for (String url : List.of(DASHBOARD + "?page=0", DASHBOARD + "?page=-1", DASHBOARD + "?page=abc",
                PROFILE + "?size=0", PROFILE + "?size=101", PROFILE + "?size=abc", PROFILE + "?cursor=abc")) {
            get(url, BOB).andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
        }
    }

    @Test
    @DisplayName("SPC-07b: 프로필 size=1은 1개와 nextCursor, size=100은 전부와 nextCursor=null, 예전 숫자 커서 cursor=0은 400")
    void profileSizeBounds() throws Exception {
        assign(alice, s2, bob);
        long s3 = otherSpaceOfBob();

        get(PROFILE + "?size=1", BOB).andExpect(status().isOk())
                .andExpect(jsonPath("$.items[*].id", contains((int) s3)))
                .andExpect(jsonPath("$.nextCursor").isString());
        get(PROFILE + "?size=100", BOB).andExpect(status().isOk())
                .andExpect(jsonPath("$.items[*].id", contains((int) s3, (int) s2, (int) s)))
                .andExpect(jsonPath("$.nextCursor").value(nullValue()));
        // 커서는 불투명 문자열이라 예전 숫자 커서는 형식 오류다 (DESIGN_REVIEW 6.16, 이슈 #40)
        get(PROFILE + "?cursor=0", BOB).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
    }

    // --- SQL 실행 수 (NFR-04) ---

    /**
     * 스페이스와 (선택) 진행 중 인계 행을 DB에 바로 넣는다. {@code receiver}가 null이면 인계 없음.
     */
    private void insertSpace(long groupId, long assignee, Long receiver) {
        Timestamp now = Timestamp.from(clock.instant());
        Long spaceId = jdbcTemplate.queryForObject("""
                INSERT INTO space (group_id, name, assignee_id, created_at, updated_at)
                VALUES (?, 'Q', ?, ?, ?) RETURNING id""", Long.class, groupId, assignee, now, now);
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

    /** alice가 OWNER이고 bob·carol·dave가 멤버인 그룹 */
    private long groupWithMembers(String name) {
        long id = createGroup(alice, name);
        join(id, alice, bob);
        join(id, alice, carol);
        join(id, alice, dave);
        return id;
    }

    private int measure(String url, int expectedItems, String itemsPath) throws Exception {
        queryCounter.reset();
        get(url, BOB).andExpect(status().isOk()).andExpect(jsonPath(itemsPath, hasSize(expectedItems)));
        return queryCounter.count();
    }

    /**
     * 1차 캐시가 행마다 반복되는 조회를 가리지 않도록 그룹·담당자·역할을 섞는다. 적은 쪽도 같은 모양(담당자 + 진행 중 인계,
     * 인수자)으로 둔다.
     */
    @Test
    @DisplayName("SPC-07c: 내 스페이스가 2개일 때와 30개일 때 대시보드·프로필 조회의 SQL 실행 수가 같다")
    void constantQueries() throws Exception {
        String dashboardUrl = DASHBOARD + "?page=1";
        String profileUrl = PROFILE + "?size=50";
        insertOngoing(s, g, bob, carol);
        insertSpace(g, dave, bob);
        get(dashboardUrl, BOB).andExpect(status().isOk());
        get(profileUrl, BOB).andExpect(status().isOk());
        int dashboardSmall = measure(dashboardUrl, 2, "$.content");
        int profileSmall = measure(profileUrl, 2, "$.items");

        List<Long> groups = List.of(g, groupWithMembers("H1"), groupWithMembers("H2"), groupWithMembers("H3"));
        for (int i = 2; i < 30; i++) {
            long groupId = groups.get(i % groups.size());
            switch (i % 3) {
                case 0 -> insertSpace(groupId, bob, null);
                case 1 -> insertSpace(groupId, bob, i % 2 == 0 ? carol : dave);
                default -> insertSpace(groupId, i % 2 == 0 ? carol : dave, bob);
            }
        }
        int dashboardLarge = measure(dashboardUrl, 7, "$.content");
        int profileLarge = measure(profileUrl, 30, "$.items");

        assertThat(dashboardSmall).isPositive();
        assertThat(profileSmall).isPositive();
        assertThat(dashboardLarge).isEqualTo(dashboardSmall);
        assertThat(profileLarge).isEqualTo(profileSmall);
    }
}
