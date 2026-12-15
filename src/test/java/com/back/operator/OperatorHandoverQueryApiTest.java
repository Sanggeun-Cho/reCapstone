package com.back.operator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.back.support.DocumentJson;
import com.back.support.OperatorQueryTestSupport;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

/**
 * 운영자의 인계 조회 L8~L10 (TEST_SPEC 10장 운영 조회 OPS-90~93, 정책 10.5, 5.6).
 */
class OperatorHandoverQueryApiTest extends OperatorQueryTestSupport {

    @BeforeEach
    void warmOperatorSession() throws Exception {
        session(OP1);
    }

    private static JsonNode tree(String body) {
        return DocumentJson.JSON.readTree(body);
    }

    private static Instant instantAt(String body, String path) {
        String value = at(body, path);
        return value == null ? null : Instant.parse(value);
    }

    /** alice가 OWNER이고 bob·carol이 멤버이며 bob이 담당자인 새 그룹의 스페이스 */
    private long spaceInNewGroup(String groupName, String spaceName) {
        long group = createGroup(alice, groupName);
        join(group, alice, bob);
        join(group, alice, carol);
        long space = createSpace(alice, group, spaceName);
        assign(alice, space, bob);
        return space;
    }

    private long groupOf(long spaceId) {
        return count("SELECT group_id FROM space WHERE id = ?", spaceId);
    }

    @Test
    @DisplayName("OPS-90: 진행 중인 인계를 서비스 전체에서 기한 이른 순으로 보고 끝난 인계는 빠진다")
    void ongoingAcrossService() throws Exception {
        // 근거: 정책 10.5 제1항, 5.6
        // given: 서로 다른 그룹의 진행 중인 인계 2건과 완료된 인계
        long s4 = spaceInNewGroup("G2", "S4");
        readyDocument(BOB, s4);
        long h2 = startOk(BOB, s4, CAROL);
        tick();
        long h1 = startByBob();
        long s5 = createSpace(alice, g, "S5");
        long h3 = completedHandoverRow(s5);

        // when
        String body = opBody("/handovers");
        // then
        assertThat(ids(body, "$.content[*].id")).containsExactly(h2, h1).doesNotContain(h3);
        Map<String, Object> row = at(body, "$.content[1]");
        assertThat(row).containsEntry("status", "ASSIGNOR_TURN").containsEntry("archived", false)
                .containsKeys("startedAt", "expiresAt", "endedAt");
        assertThat(row.get("cancelReason")).isNull();
        assertThat((Map<String, Object>) row.get("group")).containsEntry("id", (int) g).containsEntry("name", "G");
        assertThat((Map<String, Object>) row.get("space")).containsEntry("id", (int) s).containsEntry("name", "S");
        assertThat((Map<String, Object>) row.get("assignor")).containsEntry("id", (int) bob);
        assertThat((Map<String, Object>) row.get("receiver")).containsEntry("id", (int) carol);
        assertThat(instantAt(body, "$.content[1].expiresAt")).isEqualTo(instantColumn(h1, "expires_at"));
        assertThat((Object) row.get("endedAt")).isNull();

        // 전체 목록에는 완료된 인계 H3도 들어간다
        assertThat(ids(opBody("/handovers?state=ALL"), "$.content[*].id")).contains(h1, h2, h3);
    }

    @Test
    @DisplayName("OPS-91: 기한이 지난 인계는 정리 전이어도 진행 중에서 빠지고 전체 목록·상세에서 기한 만료 취소로 보인다")
    void expiredBeforeCleanup() throws Exception {
        // 근거: 정책 10.5 제1항, 5.6
        // given: 기한이 지난 인계 (정리 작업 전)
        long h1 = startByBob();
        Instant d1 = instantColumn(h1, "expires_at");
        clock.advance(Duration.between(clock.instant(), d1));

        // when / then
        assertThat(ids(opBody("/handovers"), "$.content[*].id")).doesNotContain(h1);

        String all = opBody("/handovers?state=ALL");
        Map<String, Object> row = rows(all, "$.content[?(@.id == " + h1 + ")]").getFirst();
        assertThat(row).containsEntry("status", "CANCELED").containsEntry("cancelReason", "EXPIRED");
        assertThat(Instant.parse((String) row.get("endedAt"))).isEqualTo(d1);

        String detail = opBody("/handovers/" + h1);
        assertThat((String) at(detail, "$.status")).isEqualTo("CANCELED");
        assertThat((String) at(detail, "$.cancellation.reason")).isEqualTo("EXPIRED");
        assertThat(stateOf(h1)).as("전제: 정리 작업 전").isNotEqualTo("CANCELED");
    }

    @Test
    @DisplayName("OPS-91a: 모르는 state 값은 400")
    void invalidState() throws Exception {
        // 근거: 정책 10.5 제1항
        // when / then
        for (String state : List.of("COMPLETED", "ongoing")) {
            opGet("/handovers?state=" + state).andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
        }
    }

    @Test
    @DisplayName("OPS-91b: 보관 중인 그룹의 인계는 전체 목록에 archived로 보이고 진행 중 목록에는 없다")
    void archivedGroupHandover() throws Exception {
        // 근거: 정책 10.5 제1항, 5.6
        // given: 거부로 취소된 인계가 있는 그룹을 보관
        long s5 = spaceInNewGroup("G3", "S5");
        readyDocument(BOB, s5);
        long h4 = startOk(BOB, s5, CAROL);
        signOk(BOB, h4);
        rejectOk(CAROL, h4);
        deleteGroup(alice, groupOf(s5), "G3");

        // when / then
        Map<String, Object> row = rows(opBody("/handovers?state=ALL"), "$.content[?(@.id == " + h4 + ")]")
                .getFirst();
        assertThat(row).containsEntry("archived", true).containsEntry("status", "CANCELED");
        assertThat(ids(opBody("/handovers"), "$.content[*].id")).doesNotContain(h4);
    }

    @Test
    @DisplayName("OPS-91c: 스페이스만 따로 삭제해도 그 스페이스의 인계는 archived로 보인다")
    void archivedSpaceHandover() throws Exception {
        // 근거: 정책 10.5 제1항
        // given: 거부로 취소된 인계가 있는 스페이스를 따로 삭제
        long s6 = createSpace(alice, g, "S6");
        assign(alice, s6, bob);
        readyDocument(BOB, s6);
        long h5 = startOk(BOB, s6, CAROL);
        signOk(BOB, h5);
        rejectOk(CAROL, h5);
        deleteSpaceTogether(alice, bob, s6);

        // when / then
        Map<String, Object> row = rows(opBody("/handovers?state=ALL"), "$.content[?(@.id == " + h5 + ")]")
                .getFirst();
        assertThat(row).containsEntry("archived", true);
        assertThat(ids(opBody("/handovers"), "$.content[*].id")).doesNotContain(h5);
    }

    @Test
    @DisplayName("OPS-92: 스페이스의 인계 기록과 인계 상세는 이용자 화면과 같은 형식이고 스냅샷을 포함한다")
    void sameFormatAsUserApi() throws Exception {
        // 근거: 정책 10.5 제1항, 5.6
        // given: 서명 후 거부된 인계
        long h = startByBob();
        signOk(BOB, h);
        rejectOk(CAROL, h);

        // when / then
        String userList = get("/api/v1/spaces/" + s + "/handovers", ALICE).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        String opList = opBody("/spaces/" + s + "/handovers");
        assertThat(tree(opList).get("content")).isEqualTo(tree(userList).get("content"));

        String userDetail = detailBody(ALICE, h);
        String opDetail = opBody("/handovers/" + h);
        assertThat(tree(opDetail)).isEqualTo(tree(userDetail));
        assertThat((Object) at(opDetail, "$.snapshot")).isNotNull();
    }

    @Test
    @DisplayName("OPS-92a: 그룹이 보관 중이어도 스페이스의 인계 기록과 인계 상세를 볼 수 있다")
    void archivedHandoverRecords() throws Exception {
        // 근거: 정책 10.5 제1항, 5.6
        // given: 거부된 인계가 있는 그룹을 보관
        long h = startByBob();
        signOk(BOB, h);
        rejectOk(CAROL, h);
        String before = opBody("/handovers/" + h);
        archiveG();

        // when / then
        assertThat(tree(opBody("/handovers/" + h))).isEqualTo(tree(before));
        assertThat(ids(opBody("/spaces/" + s + "/handovers"), "$.content[*].id")).containsExactly(h);
    }

    @Test
    @DisplayName("OPS-93: 영구 삭제된 그룹의 인계 기록은 404")
    void purgedHandover() throws Exception {
        // 근거: 정책 10.5 제1항, 10.5 제3항 (2.6)
        // given: 보관 기간이 지나 영구 삭제된 그룹
        long h = startByBob();
        signOk(BOB, h);
        rejectOk(CAROL, h);
        archiveG();
        clock.advance(RETENTION);
        runPurge();
        reloginOp1();

        // when / then
        opGet("/handovers/" + h).andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("NOT_FOUND"));
        opGet("/spaces/" + s + "/handovers").andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
    }
}
