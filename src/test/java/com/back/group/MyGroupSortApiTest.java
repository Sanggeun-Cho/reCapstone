package com.back.group;

import static com.back.support.CursorPages.INVALID_INPUT_DETAIL;
import static com.back.support.CursorPages.flatten;
import static com.back.support.CursorPages.token;
import static com.back.support.CursorPages.walk;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.back.auth.api.AuthDto;
import com.back.group.api.GroupDto;
import com.back.support.GroupTestSupport;
import com.back.support.QueryCounter;
import com.jayway.jsonpath.JsonPath;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * 내 그룹 정렬 선택 (#40, DESIGN_REVIEW 6.16). RECENT 기본 / NAME. 커서는 내 스페이스와 같은 불투명 문자열이다.
 */
class MyGroupSortApiTest extends GroupTestSupport {

    private static final String GROUPS = "/api/v1/groups";

    @Autowired
    private QueryCounter queryCounter;

    private String ok(String url, String email) throws Exception {
        return get(url, email).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
    }

    private static List<String> names(String body) {
        return JsonPath.read(body, "$.items[*].name");
    }

    private List<List<String>> walkNames(String query) throws Exception {
        return walk(cursor -> ok(GROUPS + "?" + query + (cursor == null ? "" : "&cursor=" + cursor), ALICE),
                "$.items[*].name");
    }

    /** alice가 `나`, `b`, `가`를 만들고, bob이 만든 `B`에 alice가 가입한다 (id: G &lt; 나 &lt; b &lt; 가 &lt; B). */
    private void fixture() {
        createGroup(alice, "나");
        createGroup(alice, "b");
        createGroup(alice, "가");
        long upperB = createGroup(bob, "B");
        join(upperB, bob, alice);
    }

    private void deleteGroup(long groupId, String name) {
        as(alice, () -> {
            groupService.delete(alice, groupId, new GroupDto.DeleteReq(name, new AuthDto.ReauthReq(PASSWORD, null)));
            return null;
        });
    }

    @Test
    @DisplayName("SORT-41: 생략·RECENT·빈 값은 id 내림차순, NAME은 대소문자 무시(동점 id 오름차순). owner는 정렬과 무관")
    void sortsMyGroups() throws Exception {
        fixture();

        for (String query : List.of("", "?sort=RECENT", "?sort=")) {
            String body = ok(GROUPS + query, ALICE);
            assertThat(names(body)).as(query).containsExactly("B", "가", "b", "나", "G");
            assertThat(JsonPath.<List<Boolean>>read(body, "$.items[*].owner")).as(query)
                    .containsExactly(false, true, true, true, true);
        }
        String byName = ok(GROUPS + "?sort=NAME", ALICE);
        assertThat(names(byName)).containsExactly("b", "B", "G", "가", "나");
        assertThat(JsonPath.<List<Boolean>>read(byName, "$.items[*].owner"))
                .containsExactly(true, false, true, true, true);

        assertThat(names(ok(GROUPS + "?sort=NAME", DAVE))).containsExactly("G");
    }

    @Test
    @DisplayName("SORT-42: NAME size=1·RECENT size=2로 끝까지 이어 읽고(삭제한 그룹 없음), 생략과 RECENT의 커서는 서로 이어진다")
    void cursorWalks() throws Exception {
        fixture();
        deleteGroup(createGroup(alice, "가가"), "가가");

        List<List<String>> byName = walkNames("sort=NAME&size=1");
        assertThat(byName).allSatisfy(page -> assertThat(page).hasSize(1));
        assertThat(flatten(byName)).containsExactly("b", "B", "G", "가", "나");

        assertThat(walkNames("sort=RECENT&size=2"))
                .containsExactly(List.of("B", "가"), List.of("b", "나"), List.of("G"));

        String omitted = JsonPath.read(ok(GROUPS + "?size=2", ALICE), "$.nextCursor");
        assertThat(names(ok(GROUPS + "?sort=RECENT&size=2&cursor=" + omitted, ALICE))).containsExactly("b", "나");
        String recent = JsonPath.read(ok(GROUPS + "?sort=RECENT&size=2", ALICE), "$.nextCursor");
        assertThat(names(ok(GROUPS + "?size=2&cursor=" + recent, ALICE))).containsExactly("b", "나");
    }

    @Test
    @DisplayName("SORT-43: 잘못된 sort·커서는 400(500 없음), cursor=는 첫 페이지, 비로그인 401")
    void invalidRequests() throws Exception {
        createGroup(alice, "가");
        createGroup(alice, "나");
        String c = JsonPath.read(ok(GROUPS + "?sort=NAME&size=1", ALICE), "$.nextCursor");

        List<String> queries = List.of(
                "sort=abc",
                "sort=name",
                "sort=RECENT&cursor=" + c,
                "cursor=" + c,
                "sort=RECENT&cursor=" + token("{\"v\":1,\"s\":\"DEADLINE\",\"id\":1,\"exp\":null}"),
                "sort=NAME&cursor=" + token("{\"v\":1,\"s\":\"NAME\",\"id\":1,\"name\":\"a\\u0000b\"}"),
                "sort=NAME&cursor=" + token("{\"v\":1,\"s\":\"NAME\",\"id\":1,\"name\":\"" + "가".repeat(51) + "\"}"),
                "cursor=5");
        for (String query : queries) {
            get(GROUPS + "?" + query, ALICE).andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("INVALID_INPUT"))
                    .andExpect(jsonPath("$.detail").value(INVALID_INPUT_DETAIL));
        }

        assertThat(names(ok(GROUPS + "?cursor=", ALICE))).containsExactly("나", "가", "G");
        get(GROUPS + "?sort=NAME", ANON).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
    }

    private record Measured(int queries, String body) {
    }

    private Measured measure(String url, int expectedItems) throws Exception {
        get(url, ALICE).andExpect(status().isOk());
        queryCounter.reset();
        String body = get(url, ALICE).andExpect(status().isOk()).andExpect(jsonPath("$.items", hasSize(expectedItems)))
                .andReturn().getResponse().getContentAsString();
        return new Measured(queryCounter.count(), body);
    }

    @Test
    @DisplayName("SORT-44: 내 그룹 2개일 때와 12개일 때 NAME·RECENT 조회의 SQL 실행 수가 같다 (NFR-04a 규모)")
    void constantQueries() throws Exception {
        createGroup(alice, "N99");
        int nameSmall = measure(GROUPS + "?sort=NAME&size=20", 2).queries();
        int recentSmall = measure(GROUPS + "?sort=RECENT&size=20", 2).queries();

        // 이름이 만든 순서와 반대로 가게 만들어, 정렬이 실제로 적용되는지도 본다
        for (int i = 0; i < 10; i++) {
            createGroup(alice, "N" + (89 - i));
        }
        Measured nameLarge = measure(GROUPS + "?sort=NAME&size=20", 12);
        int recentLarge = measure(GROUPS + "?sort=RECENT&size=20", 12).queries();

        assertThat(nameSmall).isPositive();
        assertThat(nameSmall).isEqualTo(recentSmall);
        assertThat(nameLarge.queries()).isEqualTo(nameSmall);
        assertThat(recentLarge).isEqualTo(recentSmall);
        assertThat(names(nameLarge.body()))
                .isSortedAccordingTo(Comparator.comparing((String n) -> n.toLowerCase(Locale.ROOT)));
    }

    @Test
    @DisplayName("SORT-45: 남의 그룹을 가리키는 커서를 만들어도 결과는 내 그룹 안이다")
    void forgedCursorStaysWithinMine() throws Exception {
        createGroup(alice, "가");
        long da = createGroup(alice, "다");
        long othersNa = createGroup(mallory, "나");

        String cursor = token("{\"v\":1,\"s\":\"NAME\",\"id\":" + othersNa + ",\"name\":\"나\"}");
        List<Number> ids = JsonPath.read(ok(GROUPS + "?sort=NAME&cursor=" + cursor, ALICE), "$.items[*].id");
        assertThat(ids).extracting(Number::longValue).containsExactly(da);
    }
}
