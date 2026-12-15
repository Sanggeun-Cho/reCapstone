package com.back.group;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.back.support.GroupTestSupport;
import com.jayway.jsonpath.JsonPath;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class GroupApiTest extends GroupTestSupport {

    @Test
    @DisplayName("GRP-01: 그룹을 만들면 만든 사람이 OWNER이자 첫 멤버가 되고, 생성자와 가입 이력이 남는다")
    void create() throws Exception {
        String res = post("/api/v1/groups", CAROL, body("\"name\":\"H\""))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value("H"))
                .andReturn().getResponse().getContentAsString();
        long h = ((Number) JsonPath.read(res, "$.id")).longValue();

        Map<String, Object> row = jdbcTemplate.queryForMap("SELECT owner_id, created_by FROM groups WHERE id = ?", h);
        assertThat(row.get("owner_id")).isEqualTo(carol);
        assertThat(row.get("created_by")).isEqualTo(carol);
        assertThat(count("SELECT count(*) FROM group_member WHERE group_id = ? AND user_id = ?", h, carol)).isOne();
        assertThat(count("""
                SELECT count(*) FROM group_member_history
                WHERE group_id = ? AND user_id = ? AND type = 'JOINED' AND actor_id = ?
                """, h, carol, carol)).isOne();
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "   ", "　　", "123456789012345678901234567890123456789012345678901"})
    @DisplayName("GRP-02: 그룹 이름이 비었거나 공백(전각 공백 포함)뿐이거나 51자면 400")
    void invalidName(String name) throws Exception {
        post("/api/v1/groups", CAROL, body("\"name\":\"" + name + "\""))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"a", "12345678901234567890123456789012345678901234567890", "  앞뒤 공백  "})
    @DisplayName("GRP-02b: 그룹 이름 1자, 50자(경계값)와 앞뒤 공백이 있는 이름은 만들 수 있다")
    void boundaryName(String name) throws Exception {
        post("/api/v1/groups", CAROL, body("\"name\":\"" + name + "\""))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value(name.strip()));
    }

    /**
     * 값은 JSON 이스케이프 그대로 요청 본문에 넣는다: 탭, 줄바꿈, U+0000, U+001F, U+007F, 그리고 앞뒤에서 지우지 않는
     * NEL(U+0085) 바로 안쪽의 탭
     */
    @ParameterizedTest
    @ValueSource(strings = {"a\\tb", "a\\nb", "a\\u0000b", "a\\u001fb", "a\\u007fb", "\\u0085\\ta", "a\\t\\u0085"})
    @DisplayName("GRP-02c: 그룹 이름 중간에 제어 문자가 있으면 만들기·이름 변경 모두 400, 이름은 그대로")
    void controlCharacterName(String jsonEscaped) throws Exception {
        // 근거: 정책 2.1 제1항 (지운 뒤 안쪽에 제어 문자가 남으면 쓸 수 없다)
        // given: 그룹 g(이름 "G")  when: 이름에 제어 문자를 넣어 만들기·이름 변경  then: 400, 이름 그대로
        post("/api/v1/groups", CAROL, body("\"name\":\"" + jsonEscaped + "\""))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
        patch("/api/v1/groups/" + g, ALICE, body("\"name\":\"" + jsonEscaped + "\""))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
        get("/api/v1/groups/" + g, ALICE).andExpect(status().isOk()).andExpect(jsonPath("$.name").value("G"));
    }

    @Test
    @DisplayName("GRP-02d: 앞뒤에 NBSP·U+FEFF·U+3000·U+2028·U+202F·탭·줄바꿈을 섞어 붙인 이름은 지우고 저장한다")
    void surroundingUnicodeWhitespaceIsStripped() throws Exception {
        // 근거: 정책 2.1 제1항, DESIGN_REVIEW 6.20
        // given: 그룹 g, OWNER alice
        String mixedBefore = "\\u00a0\\ufeff\\u3000\\u2028\\u202f\\t\\n";
        String mixedAfter = "\\n\\t\\u202f\\u2028\\u3000\\ufeff\\u00a0";

        // when / then
        post("/api/v1/groups", CAROL, body("\"name\":\"" + mixedBefore + "팀A" + mixedAfter + "\""))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value("팀A"));
        patch("/api/v1/groups/" + g, ALICE, body("\"name\":\"" + mixedAfter + "새 이름" + mixedBefore + "\""))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("새 이름"));
        get("/api/v1/groups/" + g, ALICE).andExpect(jsonPath("$.name").value("새 이름"));
    }

    @Test
    @DisplayName("GRP-02e: 지우는 문자만으로 된 이름은 400")
    void onlyTrimmedCharacters() throws Exception {
        // 근거: 정책 2.1 제1항 (지운 뒤 빈 이름이면 쓸 수 없다)
        // given: 그룹 g, OWNER alice
        String only = "\\u00a0\\u3000\\t";

        // when / then
        post("/api/v1/groups", CAROL, body("\"name\":\"" + only + "\""))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
        patch("/api/v1/groups/" + g, ALICE, body("\"name\":\"" + only + "\""))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
        get("/api/v1/groups/" + g, ALICE).andExpect(jsonPath("$.name").value("G"));
    }

    @Test
    @DisplayName("GRP-02f: 본문 50자 + 앞뒤 NBSP는 저장 50자, 본문 51자 + 앞뒤 NBSP는 400(500 아님)")
    void lengthIsCountedAfterStripping() throws Exception {
        // 근거: 정책 2.1 제1항 (지운 뒤 50자를 넘으면 쓸 수 없다)
        // given
        String body50 = "a".repeat(50);

        // when / then: 50자는 만들기·이름 변경 모두 성공
        post("/api/v1/groups", CAROL, body("\"name\":\"\\u00a0" + body50 + "\\u00a0\""))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value(body50));
        patch("/api/v1/groups/" + g, ALICE, body("\"name\":\"\\u00a0" + body50 + "\\u00a0\""))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value(body50));
        // 51자는 400
        post("/api/v1/groups", CAROL, body("\"name\":\"\\u00a0" + body50 + "a\\u00a0\""))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
        patch("/api/v1/groups/" + g, ALICE, body("\"name\":\"\\u00a0" + body50 + "a\\u00a0\""))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
    }

    @Test
    @DisplayName("GRP-02g: 앞이나 뒤에 NEL(U+0085)·앞에 U+001F가 붙은 이름은 400, 가운데 NEL은 기존처럼 허용")
    void nelIsNotStripped() throws Exception {
        // 근거: 정책 2.1 제1항, DESIGN_REVIEW 6.20 (NEL은 JS trim()이 지우지 않으므로 지우지 않는다)
        // given: 그룹 g, OWNER alice

        // when / then: 앞·뒤 NEL은 400
        for (String name : List.of("\\u0085팀A", "팀A\\u0085")) {
            post("/api/v1/groups", CAROL, body("\"name\":\"" + name + "\""))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
        }
        // 앞에 U+001F가 붙으면 400: Java strip()은 지우지만 JS trim()은 지우지 않으므로 남은 제어 문자다
        post("/api/v1/groups", CAROL, body("\"name\":\"\\u001f팀A\""))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
        // 가운데 NEL은 201, 그대로 저장
        post("/api/v1/groups", CAROL, body("\"name\":\"팀\\u0085A\""))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value("팀" + (char) 0x85 + "A"));
    }

    @Test
    @DisplayName("GRP-07: 내 그룹 목록에는 내가 멤버인 그룹만 나오고, OWNER인지 표시한다")
    void myGroups() throws Exception {
        long h = createGroup(alice, "H");

        get("/api/v1/groups", ALICE)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[*].id", contains((int) h, (int) g)))
                .andExpect(jsonPath("$.items[*].owner", contains(true, true)));
        get("/api/v1/groups", DAVE)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[*].name", contains("G")))
                .andExpect(jsonPath("$.items[0].owner").value(false));
        get("/api/v1/groups", MALLORY)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items", hasSize(0)))
                .andExpect(jsonPath("$.nextCursor").value(nullValue()));
    }

    @Test
    @DisplayName("GRP-07b: 커서로 이어 읽으면 중복·누락 없이 모두 나오고, 마지막 페이지의 nextCursor는 null")
    void myGroupsCursor() throws Exception {
        createGroup(alice, "H");
        createGroup(alice, "I");

        String first = get("/api/v1/groups?size=2", ALICE)
                .andExpect(jsonPath("$.items", hasSize(2)))
                .andReturn().getResponse().getContentAsString();
        // 커서는 불투명 문자열이다 (DESIGN_REVIEW 6.16, 이슈 #40)
        String cursor = JsonPath.read(first, "$.nextCursor");
        assertThat(cursor).isNotNull();

        String second = get("/api/v1/groups?size=2&cursor=" + cursor, ALICE)
                .andExpect(jsonPath("$.items", hasSize(1)))
                .andExpect(jsonPath("$.nextCursor").value(nullValue()))
                .andReturn().getResponse().getContentAsString();

        List<String> names = new ArrayList<>(JsonPath.read(first, "$.items[*].name"));
        names.addAll(JsonPath.read(second, "$.items[*].name"));
        assertThat(names).containsExactly("I", "H", "G");
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "101"})
    @DisplayName("GRP-07b: 페이지 크기가 1~100을 벗어나면 400")
    void myGroupsInvalidSize(String size) throws Exception {
        get("/api/v1/groups?size=" + size, ALICE)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
    }

    @Test
    @DisplayName("GRP-07c: 삭제한 그룹은 내 그룹 목록에 나오지 않는다")
    void deletedGroupHiddenFromList() throws Exception {
        deleteGroupG();

        get("/api/v1/groups", DAVE).andExpect(jsonPath("$.items", hasSize(0)));
        get("/api/v1/groups", ALICE).andExpect(jsonPath("$.items", hasSize(0)));
    }

    @Test
    @DisplayName("GRP-16: 멤버는 그룹 상세와 멤버 목록(이름·이메일·업무용 전화번호)을 본다")
    void memberViewsGroup() throws Exception {
        get("/api/v1/groups/" + g, DAVE)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("G"))
                .andExpect(jsonPath("$.owner.id").value(alice))
                .andExpect(jsonPath("$.owner.name").value("앨리스"))
                .andExpect(jsonPath("$.memberCount").value(4));

        get("/api/v1/groups/" + g + "/members", DAVE)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(4)))
                .andExpect(jsonPath("$[?(@.userId == " + bob + ")].email", contains(BOB)))
                .andExpect(jsonPath("$[?(@.userId == " + bob + ")].workPhone", contains("010-1234-5678")))
                .andExpect(jsonPath("$[?(@.userId == " + bob + ")].name", contains("밥")))
                .andExpect(jsonPath("$[?(@.owner == true)].userId", contains((int) alice)))
                .andExpect(jsonPath("$[*].joinedAt", hasSize(4)));
    }

    @Test
    @DisplayName("GRP-16b: 그룹 밖 사용자에게는 그룹이 없는 것처럼 404로 답한다 (존재를 드러내지 않음)")
    void outsiderCannotViewGroup() throws Exception {
        get("/api/v1/groups/" + g, MALLORY)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
        get("/api/v1/groups/" + g + "/members", MALLORY).andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("GRP-16c: 삭제한 그룹은 멤버에게도 404")
    void deletedGroupNotFound() throws Exception {
        deleteGroupG();

        get("/api/v1/groups/" + g, DAVE)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
        get("/api/v1/groups/" + g + "/members", DAVE).andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("GRP-16c: 없는 그룹은 404")
    void unknownGroupNotFound() throws Exception {
        get("/api/v1/groups/999999", DAVE).andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("GRP-18: 그룹 이름은 OWNER만 바꾼다")
    void rename() throws Exception {
        patch("/api/v1/groups/" + g, ALICE, body("\"name\":\"G2\""))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("G2"));
        patch("/api/v1/groups/" + g, BOB, body("\"name\":\"G3\""))
                .andExpect(status().isForbidden());

        assertThat(jdbcTemplate.queryForObject("SELECT name FROM groups WHERE id = ?", String.class, g))
                .isEqualTo("G2");
    }

    @Test
    @DisplayName("GRP-18: 이름 변경도 이름 규칙(1~50자)을 따른다")
    void renameInvalid() throws Exception {
        patch("/api/v1/groups/" + g, ALICE, body("\"name\":\" \"")).andExpect(status().isBadRequest());
    }

    private void deleteGroupG() throws Exception {
        post("/api/v1/groups/" + g + "/deletion", ALICE, body("\"confirmName\":\"G\"," + REAUTH))
                .andExpect(status().isNoContent());
    }

    @Test
    @DisplayName("GRP-16: 멤버 목록의 이메일 순서와 관계없이 네 명이 모두 나온다")
    void membersContainAll() throws Exception {
        get("/api/v1/groups/" + g + "/members", ALICE)
                .andExpect(jsonPath("$[*].email", containsInAnyOrder(ALICE, BOB, CAROL, DAVE)));
    }
}
