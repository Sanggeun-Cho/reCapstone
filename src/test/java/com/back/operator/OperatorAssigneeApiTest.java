package com.back.operator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.back.operator.api.OperatorDto;
import com.back.support.OperatorActionTestSupport;
import com.jayway.jsonpath.JsonPath;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 운영자의 스페이스 담당자 지정·비우기 (TEST_SPEC 10장 OPS-135~139c, 정책 10.7 제5항, 3.2, 3.3, 이슈 #44).
 */
class OperatorAssigneeApiTest extends OperatorActionTestSupport {

    private static String assignmentChanges(long spaceId) {
        return "/api/v1/spaces/" + spaceId + "/assignment-changes";
    }

    /** S 담당 bob, bob의 작성 중 문서, bob 대화 기록 2개, 진행 중 H(bob → carol) */
    private long bobWithOngoingHandover() throws Exception {
        long h = startByBob();
        insertMessage(s, bob, "질문1", "답변1");
        insertMessage(s, bob, "질문2", "답변2");
        clearNotifications();
        return h;
    }

    private void assertChange(long spaceId, String type, Long from, Long to) {
        Map<String, Object> change = lastAssignmentChange(spaceId);
        assertThat(change.get("type")).isEqualTo(type);
        assertThat(change.get("from_user_id") == null ? null : ((Number) change.get("from_user_id")).longValue())
                .isEqualTo(from);
        assertThat(change.get("to_user_id") == null ? null : ((Number) change.get("to_user_id")).longValue())
                .isEqualTo(to);
        assertThat(((Number) change.get("actor_id")).longValue()).isEqualTo(op1);
        assertThat(change.get("reason")).isEqualTo(OPERATOR_ACTION_REASON);
    }

    @Test
    @DisplayName("OPS-135: 담당 bob·진행 중 H인 S의 담당자를 dave로 바꾸면 긴급 재지정과 같은 효과(H 취소, 문서 고정, 대화 기록 리셋), 변경 이력 actor op1·사유 '운영자 조치', 알림")
    void changeAssigneeActsLikeForcedReassignment() throws Exception {
        // 근거: 정책 10.7 제5항·제8항, 3.3, 11.1, 6.17 긴급 재지정 알림 규칙
        // given
        long h = bobWithOngoingHandover();

        // when
        String body = changeAssignee(s, dave).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();

        // then: 응답
        assertThat(JsonPath.<Integer>read(body, "$.id").longValue()).isEqualTo(s);
        assertThat(JsonPath.<String>read(body, "$.name")).isEqualTo("S");
        assertThat(JsonPath.<Integer>read(body, "$.assignee.id").longValue()).isEqualTo(dave);
        // then: 긴급 재지정 효과
        assertThat(stateOf(h)).isEqualTo("CANCELED");
        assertThat(column(h, "cancel_reason")).isEqualTo("FORCED_REASSIGNMENT");
        assertThat(longColumn(h, "canceled_by")).isEqualTo(op1);
        assertThat(documentStatusOf(s, bob)).isEqualTo("FROZEN:FORCED_REASSIGNMENT");
        assertThat(resetMessagesOf(s, bob)).isEqualTo(2);
        assertChange(s, "FORCED", bob, dave);
        assertOperationLog("ASSIGNEE_CHANGED", "SPACE", s, REASON, op1);
        // then: 알림
        assertThat(notificationRows(bob, "UNASSIGNED")).isEqualTo(1);
        assertThat(notificationRows(dave, "ASSIGNED")).isEqualTo(1);
        assertThat(notificationRows(alice, "ASSIGNEE_CHANGED_BY_OPERATOR")).isEqualTo(1);
        assertThat(notificationRows(alice, "HANDOVER_CANCELLED")).isEqualTo(1);
        assertThat(notificationRows(carol, "HANDOVER_CANCELLED")).isEqualTo(1);
        assertThat(notificationRows(bob, "HANDOVER_CANCELLED")).isZero();
        assertThat(notificationRows(dave, "HANDOVER_CANCELLED")).isZero();
    }

    @Test
    @DisplayName("OPS-135a: 운영자 담당자 변경으로 취소된 H의 상세는 cancellation {reason: FORCED_REASSIGNMENT, by: null}")
    void operatorHiddenInForcedCancellation() throws Exception {
        // 근거: 정책 10.7 제8항
        // given
        long h = bobWithOngoingHandover();
        changeAssignee(s, dave).andExpect(status().isOk());

        // when
        String detail = detailBody(ALICE, h);

        // then
        assertThat(JsonPath.<String>read(detail, "$.cancellation.reason")).isEqualTo("FORCED_REASSIGNMENT");
        assertThat(JsonPath.<Object>read(detail, "$.cancellation.by")).isNull();
        assertThat(detail).doesNotContain("운영자1");
    }

    @Test
    @DisplayName("OPS-136: 담당 bob·alice의 삭제 요청 대기인 S를 비우면 200 assignee null, FORCED to null, 삭제 요청 INVALIDATED, bob UNASSIGNED·alice ASSIGNEE_CHANGED_BY_OPERATOR")
    void clearAssigneeInvalidatesDeletionRequest() throws Exception {
        // 근거: 정책 10.7 제5항, 3.3, 3.4
        // given
        requestDeletionOk(ALICE, s);
        clearNotifications();

        // when
        changeAssignee(s, null).andExpect(status().isOk()).andExpect(jsonPath("$.assignee").isEmpty());

        // then
        assertThat(assigneeOf(s)).isNull();
        assertChange(s, "FORCED", bob, null);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT status FROM space_deletion_request WHERE space_id = ? ORDER BY id DESC LIMIT 1",
                String.class, s)).isEqualTo("INVALIDATED");
        assertThat(notificationRows(bob, "UNASSIGNED")).isEqualTo(1);
        assertThat(notificationRows(alice, "ASSIGNEE_CHANGED_BY_OPERATOR")).isEqualTo(1);
    }

    @Test
    @DisplayName("OPS-136: 진행 중 H가 있는 S를 비우면 H 취소, bob 문서 '인계 없이 종료', bob 대화 기록 리셋")
    void clearAssigneeCancelsHandover() throws Exception {
        // 근거: 정책 10.7 제5항, 3.3
        // given
        long h = bobWithOngoingHandover();

        // when
        changeAssignee(s, null).andExpect(status().isOk()).andExpect(jsonPath("$.assignee").isEmpty());

        // then
        assertThat(column(h, "cancel_reason")).isEqualTo("FORCED_REASSIGNMENT");
        assertThat(documentStatusOf(s, bob)).isEqualTo("FROZEN:FORCED_REASSIGNMENT");
        assertThat(resetMessagesOf(s, bob)).isEqualTo(2);
        assertChange(s, "FORCED", bob, null);
    }

    @Test
    @DisplayName("OPS-136a: 기한이 지났지만 정리 전인 H가 있으면 담당자 변경 200, H는 EXPIRED로 정리된다(FORCED_REASSIGNMENT 아님)")
    void expiredHandoverIsExpiredNotForced() throws Exception {
        // 근거: 정책 5.5 제3항, TEST_SPEC EXP-11
        // given
        long h = startByBob();
        passExpiry();

        // when
        changeAssignee(s, carol).andExpect(status().isOk());

        // then
        assertThat(stateOf(h)).isEqualTo("CANCELED");
        assertThat(column(h, "cancel_reason")).isEqualTo("EXPIRED");
        assertThat(assigneeOf(s)).isEqualTo(carol);
    }

    @Test
    @DisplayName("OPS-137: 한 번도 담당자가 없던 S2에 carol을 지정하면 INITIAL, actor op1. carol ASSIGNED, alice ASSIGNEE_CHANGED_BY_OPERATOR")
    void initialAssignmentByOperator() throws Exception {
        // 근거: 정책 3.2 (최초 지정, 실행자 OWNER 또는 운영자)
        // when
        changeAssignee(s2, carol).andExpect(status().isOk()).andExpect(jsonPath("$.assignee.id").value(carol));

        // then
        assertChange(s2, "INITIAL", null, carol);
        assertThat(notificationRows(carol, "ASSIGNED")).isEqualTo(1);
        assertThat(notificationRows(alice, "ASSIGNEE_CHANGED_BY_OPERATOR")).isEqualTo(1);
    }

    @Test
    @DisplayName("OPS-137: 비운 S에 carol을 지정하면 REFILL, actor op1")
    void refillByOperator() throws Exception {
        // 근거: 정책 3.2 (공석 충원)
        // given
        changeAssignee(s, null).andExpect(status().isOk());
        clearNotifications();

        // when
        changeAssignee(s, carol).andExpect(status().isOk());

        // then
        assertChange(s, "REFILL", null, carol);
        assertThat(notificationRows(carol, "ASSIGNED")).isEqualTo(1);
        assertThat(notificationRows(alice, "ASSIGNEE_CHANGED_BY_OPERATOR")).isEqualTo(1);
    }

    @Test
    @DisplayName("OPS-138: 지금 담당자와 같은 사람 / 그룹 밖 mallory / 담당자 없는 S2 비우기는 400 INVALID_INPUT / NOT_GROUP_MEMBER / INVALID_INPUT, 운영 기록 없음")
    void invalidAssigneeChanges() throws Exception {
        // 근거: 정책 10.7 제5항 (새 담당자는 그 그룹의 멤버)
        // when / then
        changeAssignee(s, bob).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_INPUT"));
        changeAssignee(s, mallory).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("NOT_GROUP_MEMBER"));
        changeAssignee(s2, null).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
        assertThat(assigneeOf(s)).isEqualTo(bob);
        assertThat(operationLogCount()).isZero();
    }

    @Test
    @DisplayName("OPS-139: S 담당 alice(OWNER 겸임)를 bob으로 바꾸면 alice에게 UNASSIGNED 1개만 (ASSIGNEE_CHANGED_BY_OPERATOR 없음)")
    void ownerAsPreviousAssigneeGetsOneNotification() throws Exception {
        // 근거: 정책 11.1 제2항 (한 사람에 한 번)
        // given
        forceReassign(s, alice);
        clearNotifications();

        // when
        changeAssignee(s, bob).andExpect(status().isOk());

        // then
        assertThat(notifications(ALICE)).extracting(n -> n.get("type")).containsExactly("UNASSIGNED");
    }

    @Test
    @DisplayName("OPS-139: S 담당 bob을 alice(OWNER)로 바꾸면 alice에게 ASSIGNED 1개만")
    void ownerAsNewAssigneeGetsOneNotification() throws Exception {
        // 근거: 정책 11.1 제2항
        // when
        changeAssignee(s, alice).andExpect(status().isOk());

        // then
        assertThat(notifications(ALICE)).extracting(n -> n.get("type")).containsExactly("ASSIGNED");
    }

    @Test
    @DisplayName("OPS-139a: 운영자 변경 뒤 이전 담당자 bob은 변경 이력 404, alice에게는 actor {name: '운영자', withdrawn: false}, reason '운영자 조치'. 알림에 op1 이름·사유 없음")
    void operatorNameHiddenInHistoryAndNotifications() throws Exception {
        // 근거: 정책 10.7 제8항, 7.7 제2항
        // given
        bobWithOngoingHandover();
        changeAssignee(s, dave).andExpect(status().isOk());

        // when / then
        get(assignmentChanges(s), BOB).andExpect(status().isNotFound());
        String history = get(assignmentChanges(s), ALICE).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        List<Map<String, Object>> byOperator = JsonPath.read(history, "$[?(@.reason == '운영자 조치')]");
        assertThat(byOperator).hasSize(1);
        @SuppressWarnings("unchecked")
        Map<String, Object> actor = (Map<String, Object>) byOperator.getFirst().get("actor");
        assertThat(actor.get("name")).isEqualTo("운영자");
        assertThat(actor.get("withdrawn")).isEqualTo(false);
        assertThat(history).doesNotContain("운영자1").doesNotContain(REASON + "\"");

        String notices = notificationsBody(ALICE);
        assertThat(notices).doesNotContain("운영자1").doesNotContain("\"" + REASON);
        assertThat(message(only(ALICE, "ASSIGNEE_CHANGED_BY_OPERATOR"))).contains("운영자");
    }

    @Test
    @DisplayName("OPS-139b: 그룹이 보관 중인 S / 따로 삭제한 S2(그룹 활성)의 담당자 변경은 404 NOT_FOUND ×2")
    void archivedSpacesAreNotFound() throws Exception {
        // 근거: 정책 4.3 제5항
        // given
        archiveSpaceRow(s2, clock.instant());

        // when / then
        changeAssignee(s2, carol).andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("NOT_FOUND"));
        archiveGroupRow(g, clock.instant());
        changeAssignee(s, carol).andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("NOT_FOUND"));
        assertThat(operationLogCount()).isZero();
    }

    @Test
    @DisplayName("OPS-139c: 운영자 담당자 변경과 bob의 인계 시작이 동시에 오면 직렬화되어 500이 없고, 담당자는 carol, 진행 중 인계는 없다")
    void changeRacingHandoverStart() throws Exception {
        // 근거: 이슈 #44 "잠금 순서" (그룹 → 스페이스)
        // given
        readyDocument();
        OperatorDto.AssigneeReq req = validAssigneeReq(carol);

        // when (업무 오류가 아닌 예외가 나오면 race가 실패시킨다)
        List<Outcome> outcomes = race(
                () -> as(op1, () -> actionService.changeAssignee(op1, s, req)),
                () -> startAs(bob, s, DAVE));

        // then
        assertThat(outcomes.get(0).succeeded()).as("운영자 변경은 어느 순서든 성공").isTrue();
        assertThat(assigneeOf(s)).isEqualTo(carol);
        assertThat(signingRows(s)).isZero();
    }

    @Test
    @DisplayName("OPS-139c: 운영자가 dave를 지정하는 동안 alice가 dave를 제거하면 직렬화되어 500이 없고, dave가 담당자이면 dave는 멤버다")
    void changeRacingMemberRemoval() throws Exception {
        // 근거: 이슈 #44 "잠금 순서" (그룹 → 스페이스)
        // given
        OperatorDto.AssigneeReq req = validAssigneeReq(dave);

        // when
        race(() -> as(op1, () -> actionService.changeAssignee(op1, s, req)),
                () -> as(alice, () -> { groupService.removeMember(alice, g, dave); return "removed"; }));

        // then
        Long assignee = assigneeOf(s);
        if (assignee != null && assignee == dave) {
            assertThat(isMember(g, dave)).isTrue();
        } else {
            assertThat(assignee).isEqualTo(bob);
            assertThat(isMember(g, dave)).isFalse();
        }
    }
}
