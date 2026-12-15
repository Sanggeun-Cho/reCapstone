package com.back.space;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.back.support.HandoverTestSupport;
import com.jayway.jsonpath.JsonPath;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 그룹의 스페이스 목록(OWNER) 정렬 선택 (#40, DESIGN_REVIEW 6.16). OLDEST 기본 / RECENT / NAME. 진행 중 인계 값까지 보려고
 * 실제 인계 행을 만드는 {@link HandoverTestSupport}를 쓴다.
 */
class GroupSpaceSortApiTest extends HandoverTestSupport {

    private String list(String query) {
        return "/api/v1/groups/" + g + "/spaces?size=20" + query;
    }

    private String ok(String url, String email) throws Exception {
        return get(url, email).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
    }

    private void rename(long spaceId, String name) throws Exception {
        patch("/api/v1/spaces/" + spaceId, ALICE, body("\"name\":\"" + name + "\"")).andExpect(status().isOk());
    }

    private long ga;
    private long upperA;
    private long lowerA;
    private long handoverId;

    /**
     * S를 `나`, S2를 `b`로 바꾸고 `가`, `a`, `A`를 만든다(id: 나 &lt; b &lt; 가 &lt; a &lt; A). 소문자 `a`의 id가 더 작아 대소문자를
     * 구분하는 정렬과 결과가 다르다. `가`는 bob 담당이고 bob→carol 인계가
     * 진행 중이며, `나`(bob 담당)에는 대기 중인 삭제 요청이 있다. `b`는 담당자가 없다.
     */
    private void fixture() throws Exception {
        rename(s, "나");
        rename(s2, "b");
        ga = createSpace(alice, g, "가");
        assign(alice, ga, bob);
        lowerA = createSpace(alice, g, "a");
        upperA = createSpace(alice, g, "A");
        readyDocument(BOB, ga);
        handoverId = startOk(BOB, ga, CAROL);
        post("/api/v1/spaces/" + s + "/deletion-request", ALICE, body(REAUTH)).andExpect(status().isOk());
    }

    private static List<String> names(String body) {
        return JsonPath.read(body, "$.content[*].name");
    }

    /** 이름으로 항목을 찾아 정렬과 상관없는 값을 확인한다. */
    private void assertRowValues(String body) {
        List<Number> handover = JsonPath.read(body, "$.content[?(@.name == '가')].ongoingHandoverId");
        assertThat(handover).singleElement().satisfies(v -> assertThat(v.longValue()).isEqualTo(handoverId));
        List<Number> naAssignee = JsonPath.read(body, "$.content[?(@.name == '나')].assignee.id");
        assertThat(naAssignee).singleElement().satisfies(v -> assertThat(v.longValue()).isEqualTo(bob));
        List<Boolean> naPending = JsonPath.read(body, "$.content[?(@.name == '나')].deletionPending");
        assertThat(naPending).containsExactly(true);
        List<Object> bAssignee = JsonPath.read(body, "$.content[?(@.name == 'b')].assignee");
        assertThat(bAssignee).hasSize(1).containsOnlyNulls();
    }

    @Test
    @DisplayName("SORT-31: 생략·OLDEST·빈 값은 만든 순, RECENT는 만든 역순, NAME은 대소문자 무시(동점 id 오름차순). 행 값은 정렬과 무관")
    void sortsGroupSpaces() throws Exception {
        fixture();
        List<String> created = List.of("나", "b", "가", "a", "A");

        for (String query : List.of("", "&sort=OLDEST", "&sort=")) {
            String body = ok(list(query), ALICE);
            assertThat(names(body)).as(query).containsExactlyElementsOf(created);
            assertRowValues(body);
        }
        String recent = ok(list("&sort=RECENT"), ALICE);
        assertThat(names(recent)).containsExactly("A", "a", "가", "b", "나");
        assertRowValues(recent);

        String byName = ok(list("&sort=NAME"), ALICE);
        assertThat(names(byName)).containsExactly("a", "A", "b", "가", "나");
        List<Number> ids = JsonPath.read(byName, "$.content[*].id");
        assertThat(ids.subList(0, 2)).extracting(Number::longValue).containsExactly(lowerA, upperA);
        assertRowValues(byName);
    }

    @Test
    @DisplayName("SORT-32: NAME 2페이지(size=2)는 b, 가이고 totalElements=5, totalPages=3")
    void namePaging() throws Exception {
        fixture();

        get("/api/v1/groups/" + g + "/spaces?sort=NAME&page=2&size=2", ALICE).andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].name", contains("b", "가")))
                .andExpect(jsonPath("$.totalElements").value(5))
                .andExpect(jsonPath("$.totalPages").value(3));
    }

    @Test
    @DisplayName("SORT-33: 형식 오류 400은 그룹 존재와 무관, 권한 판정(403·404)·비로그인 401은 정렬과 무관")
    void validationAndAuthorization() throws Exception {
        String base = "/api/v1/groups/" + g + "/spaces";
        for (String email : List.of(ALICE, MALLORY)) {
            get(base + "?sort=abc", email).andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
        }
        get(base + "?sort=name", ALICE).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
        get("/api/v1/groups/999999999/spaces?sort=abc", ALICE).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT"));

        get(base + "?sort=NAME", DAVE).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));
        get(base + "?sort=NAME", MALLORY).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
        get(base + "?sort=NAME", ANON).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
    }
}
