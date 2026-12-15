package com.back.operator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.back.group.api.GroupDto;
import com.back.support.OperatorQueryTestSupport;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 운영자의 그룹·스페이스·이력 조회 L3~L7 (TEST_SPEC 10장 운영 조회 OPS-82~89a, 정책 10.5, 2.6).
 */
class OperatorGroupQueryApiTest extends OperatorQueryTestSupport {

    /** op1 확인 세션은 로그인할 때 시계를 한 구간 넘기므로 기준 시각을 잡기 전에 먼저 만든다. */
    @BeforeEach
    void warmOperatorSession() throws Exception {
        session(OP1);
    }

    private static String q(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }

    private static Instant instantAt(String body, String path) {
        String value = at(body, path);
        return value == null ? null : Instant.parse(value);
    }

    private List<Long> groupIds(String query) throws Exception {
        return ids(opBody("/groups" + query), "$.content[*].id");
    }

    @Test
    @DisplayName("OPS-82: 그룹 목록은 보관 중 포함이고 상태·이름으로 거르며 잘못된 상태와 101자 검색어는 400")
    void listGroups() throws Exception {
        // 근거: 정책 10.5 제1항, 2.6 제1항
        // given: 보관 중인 그룹과 같은 이름이 겹치는 활성 그룹
        long g2 = createGroup(alice, "가나다 보관");
        deleteGroup(alice, g2, "가나다 보관");
        long g3 = createGroup(alice, "가나다");

        // when / then
        assertThat(groupIds("")).containsExactly(g3, g2, g);
        assertThat(groupIds("?state=ACTIVE")).containsExactly(g3, g);
        assertThat(groupIds("?state=ARCHIVED")).containsExactly(g2);
        assertThat(groupIds("?q=" + q("가나"))).containsExactly(g3, g2);
        assertThat(groupIds("?q=" + q("가나") + "&state=ARCHIVED")).containsExactly(g2);
        assertThat(groupIds("?q=" + q("%"))).isEmpty();

        String body = opBody("/groups");
        Map<String, Object> archived = rows(body, "$.content[?(@.id == " + g2 + ")]").getFirst();
        assertThat(archived).containsKeys("owner", "memberCount", "spaceCount", "createdAt");
        assertThat(archived.get("deletedAt")).isNotNull();
        Map<String, Object> active = rows(body, "$.content[?(@.id == " + g + ")]").getFirst();
        assertThat(active.get("deletedAt")).isNull();
        assertThat(active).containsEntry("memberCount", 4).containsEntry("spaceCount", 2);
        assertThat((Map<String, Object>) active.get("owner")).containsEntry("id", (int) alice)
                .containsEntry("withdrawn", false);

        opGet("/groups?state=DELETED").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
        opGet("/groups?q=" + "a".repeat(101)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
    }

    @Test
    @DisplayName("OPS-83: 그룹 상세는 OWNER·생성자·멤버 전부·스페이스 전부(따로 삭제 포함)를 보이고, 목록의 스페이스 수는 따로 삭제한 것을 뺀다")
    void groupDetail() throws Exception {
        // 근거: 정책 10.5 제1항, 2.2
        // given: 따로 삭제한 스페이스, 가입 순서, OWNER 양도
        deleteSpaceAlone(alice, s2);
        long s3 = createSpace(alice, g, "S3");
        // 가입 순이 번호 순과 다르도록 가입 시각을 직접 정한다: alice, dave, carol, bob
        Instant base = clock.instant();
        long[] joinOrder = {alice, dave, carol, bob};
        for (int i = 0; i < joinOrder.length; i++) {
            jdbcTemplate.update("UPDATE group_member SET joined_at = ? WHERE group_id = ? AND user_id = ?",
                    java.sql.Timestamp.from(base.minusSeconds(100 - i)), g, joinOrder[i]);
        }
        as(alice, () -> groupService.transferOwner(alice, g, new GroupDto.TransferReq(bob, PASSWORD_REAUTH)));

        // when
        String body = opBody("/groups/" + g);
        // then
        assertThat(longAt(body, "$.owner.id")).isEqualTo(bob);
        assertThat(longAt(body, "$.creator.id")).isEqualTo(alice);
        assertThat((Object) at(body, "$.deletedAt")).isNull();
        assertThat((Object) at(body, "$.restoreDeadline")).isNull();
        assertThat((Boolean) at(body, "$.ownerWithdrawn")).isFalse();

        List<Map<String, Object>> members = rows(body, "$.members");
        assertThat(members).extracting(m -> ((Number) m.get("userId")).longValue())
                .containsExactly(alice, dave, carol, bob);
        assertThat(members.get(3)).containsEntry("email", BOB).containsEntry("workPhone", "010-1234-5678")
                .containsEntry("owner", true).containsEntry("withdrawn", false).containsKey("joinedAt");
        assertThat(members.get(0)).containsEntry("owner", false).containsEntry("withdrawn", false);

        List<Map<String, Object>> spaces = rows(body, "$.spaces");
        assertThat(spaces).extracting(sp -> ((Number) sp.get("id")).longValue()).containsExactly(s, s2, s3);
        assertThat(spaces.get(0).get("deletedAt")).isNull();
        assertThat(spaces.get(1).get("deletedAt")).isNotNull();
        assertThat(spaces.get(2).get("deletedAt")).isNull();
        assertThat((Map<String, Object>) spaces.get(0).get("assignee")).containsEntry("id", (int) bob);

        Map<String, Object> row = rows(opBody("/groups"), "$.content[?(@.id == " + g + ")]").getFirst();
        assertThat(row).containsEntry("spaceCount", 2);
    }

    @Test
    @DisplayName("OPS-84: 보관 중인 그룹은 삭제 시각과 복구 기한(삭제 + 30일)을 보이고 스페이스 수는 보관 전과 같다")
    void archivedGroup() throws Exception {
        // 근거: 정책 10.5 제1항, 2.6 제1항
        // given: 보관 중인 그룹
        Instant t = clock.instant();
        archiveG();

        // when
        String body = opBody("/groups/" + g);
        // then
        assertThat(instantAt(body, "$.deletedAt")).isEqualTo(t);
        assertThat(instantAt(body, "$.restoreDeadline")).isEqualTo(t.plus(RETENTION));
        assertThat((Boolean) at(body, "$.ownerWithdrawn")).isFalse();
        assertThat((Object) at(body, "$.spaces[0].deletedAt")).isNull();

        Map<String, Object> row = rows(opBody("/groups?state=ARCHIVED"), "$.content[?(@.id == " + g + ")]")
                .getFirst();
        assertThat(row).containsEntry("spaceCount", 2);
    }

    @Test
    @DisplayName("OPS-85: 보관 중에 OWNER가 탈퇴하면 ownerWithdrawn이고 OWNER와 멤버 목록에 탈퇴 표시가 붙는다")
    void ownerWithdrawn() throws Exception {
        // 근거: 정책 10.5 제1항, 2.6 제5항
        // given: 보관 중인 그룹의 OWNER가 탈퇴
        archiveG();
        withdraw(alice);

        // when
        String body = opBody("/groups/" + g);
        // then
        assertThat((Boolean) at(body, "$.ownerWithdrawn")).isTrue();
        assertThat(longAt(body, "$.owner.id")).isEqualTo(alice);
        assertThat((Boolean) at(body, "$.owner.withdrawn")).isTrue();
        Map<String, Object> aliceRow = rows(body, "$.members[?(@.userId == " + alice + ")]").getFirst();
        assertThat(aliceRow).containsEntry("withdrawn", true);
    }

    @Test
    @DisplayName("OPS-86: 보관 기간이 지났어도 영구 삭제 전이면 보이고, 영구 삭제 뒤에는 404")
    void pastRetentionUntilPurged() throws Exception {
        // 근거: 정책 10.5 제1항, 2.6 제1항, 10.5 제3항
        // given: 보관 기간이 지난 그룹
        archiveG();
        clock.advance(RETENTION.plusSeconds(1));
        reloginOp1();

        // when / then
        String body = opBody("/groups/" + g);
        assertThat(instantAt(body, "$.restoreDeadline")).isBefore(clock.instant());
        opGet("/spaces/" + s).andExpect(status().isOk());
        opGet("/groups/" + g + "/member-history").andExpect(status().isOk());

        // 영구 삭제 작업을 돌린 뒤
        runPurge();

        for (String path : List.of("/groups/" + g, "/spaces/" + s, "/groups/" + g + "/member-history")) {
            opGet(path).andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("NOT_FOUND"));
        }
    }

    @Test
    @DisplayName("OPS-87: 스페이스 상세와 그룹 상세에 진행 중인 인계가 보인다")
    void ongoingHandover() throws Exception {
        // 근거: 정책 10.5 제1항
        // given: 진행 중인 인계
        long h = startByBob();
        Instant d = instantColumn(h, "expires_at");

        // when
        String space = opBody("/spaces/" + s);
        // then
        assertThat(longAt(space, "$.ongoingHandover.id")).isEqualTo(h);
        assertThat((String) at(space, "$.ongoingHandover.status")).isEqualTo("ASSIGNOR_TURN");
        assertThat(instantAt(space, "$.ongoingHandover.expiresAt")).isEqualTo(d);
        assertThat((Object) at(space, "$.deletedAt")).isNull();
        assertThat((Object) at(space, "$.group.deletedAt")).isNull();
        assertThat(longAt(space, "$.group.id")).isEqualTo(g);
        assertThat((String) at(space, "$.name")).isEqualTo("S");
        assertThat((String) at(space, "$.group.name")).isEqualTo("G");
        assertThat(longAt(space, "$.assignee.id")).isEqualTo(bob);

        String group = opBody("/groups/" + g);
        Map<String, Object> row = rows(group, "$.spaces[?(@.id == " + s + ")]").getFirst();
        assertThat((Map<String, Object>) row.get("ongoingHandover")).containsEntry("id", (int) h)
                .containsEntry("status", "ASSIGNOR_TURN");
    }

    @Test
    @DisplayName("OPS-87a: 기한이 지난 인계는 정리 작업 전이어도 진행 중으로 보이지 않는다")
    void expiredHandoverIsNotOngoing() throws Exception {
        // 근거: 정책 10.5 제1항
        // given: 기한이 지난 인계 (정리 작업 전)
        long h = startByBob();
        clock.advance(Duration.between(clock.instant(), instantColumn(h, "expires_at")));

        // when / then
        assertThat((Object) at(opBody("/spaces/" + s), "$.ongoingHandover")).isNull();
        Map<String, Object> row = rows(opBody("/groups/" + g), "$.spaces[?(@.id == " + s + ")]").getFirst();
        assertThat(row.get("ongoingHandover")).isNull();
    }

    @Test
    @DisplayName("OPS-87b: 그룹만 보관된 스페이스와 따로 삭제한 스페이스의 삭제 시각·복구 기한 구분")
    void archivedSpaces() throws Exception {
        // 근거: 정책 10.5 제1항, 2.6 제3항
        // given: 거부로 취소된 인계, 따로 삭제한 스페이스, 보관 중인 그룹
        long h = startByBob();
        signOk(BOB, h);
        rejectOk(CAROL, h);
        Instant t2 = clock.instant();
        deleteSpaceAlone(alice, s2);
        tick();
        Instant t3 = clock.instant();
        archiveG();

        // when / then
        String space = opBody("/spaces/" + s);
        assertThat(instantAt(space, "$.group.deletedAt")).isEqualTo(t3);
        assertThat((Object) at(space, "$.deletedAt")).isNull();
        assertThat((Object) at(space, "$.restoreDeadline")).isNull();
        assertThat((Object) at(space, "$.ongoingHandover")).isNull();

        String other = opBody("/spaces/" + s2);
        assertThat(instantAt(other, "$.deletedAt")).isEqualTo(t2);
        assertThat(instantAt(other, "$.restoreDeadline")).isEqualTo(t2.plus(RETENTION));
        assertThat(instantAt(other, "$.group.deletedAt")).isEqualTo(t3);
    }

    @Test
    @DisplayName("OPS-88: 멤버 이력은 기존 형식으로 최근 순 페이지이고 보관 중이어도 보인다")
    void memberHistory() throws Exception {
        // 근거: 정책 10.5 제1항 (2.3)
        // given: 가입·제거 이력과 보관 중인 그룹
        tick();
        join(g, alice, mallory);
        tick();
        as(alice, () -> {
            groupService.removeMember(alice, g, dave);
            return null;
        });
        tick();
        archiveG();

        // when
        String body = opBody("/groups/" + g + "/member-history?size=2");
        // then
        List<Map<String, Object>> rows = rows(body, "$.content");
        assertThat(rows).hasSize(2);
        assertThat(rows.get(0)).containsEntry("type", "REMOVED");
        assertThat((Map<String, Object>) rows.get(0).get("user")).containsEntry("id", (int) dave);
        assertThat(rows.get(1)).containsEntry("type", "JOINED");
        assertThat((Map<String, Object>) rows.get(1).get("user")).containsEntry("id", (int) mallory);
        assertThat(rows.get(0)).containsOnlyKeys("user", "type", "actor", "occurredAt");
        assertThat(longAt(body, "$.totalElements"))
                .isEqualTo(count("SELECT count(*) FROM group_member_history WHERE group_id = ?", g));
    }

    @Test
    @DisplayName("OPS-89: 담당자 변경 이력은 기존 형식으로 최근 순이고 보관 중이어도 보인다")
    void assignmentChanges() throws Exception {
        // 근거: 정책 10.5 제1항 (3.2)
        // given: 긴급 재지정 이력과 보관 중인 그룹
        tick();
        forceReassign(s, carol);
        archiveG();

        // when
        String body = opBody("/spaces/" + s + "/assignment-changes");
        // then
        List<Map<String, Object>> rows = rows(body, "$.content");
        assertThat(rows).extracting(row -> row.get("type")).containsExactly("FORCED", "INITIAL");
        assertThat(rows.get(0)).containsEntry("reason", "연락 두절")
                .containsOnlyKeys("id", "type", "from", "to", "actor", "reason", "occurredAt");
        assertThat((Map<String, Object>) rows.get(0).get("to")).containsEntry("id", (int) carol);
    }

    @Test
    @DisplayName("OPS-89a: 없는 그룹·스페이스·인계 번호는 404")
    void unknownTargets() throws Exception {
        // 근거: 정책 10.5 제1항
        // given: 없는 번호
        long none = 999_999;
        // when / then
        for (String path : List.of("/groups/" + none, "/groups/" + none + "/member-history", "/spaces/" + none,
                "/spaces/" + none + "/assignment-changes", "/spaces/" + none + "/handovers",
                "/spaces/" + none + "/chat-archives", "/handovers/" + none)) {
            opGet(path).andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("NOT_FOUND"));
        }
    }
}
