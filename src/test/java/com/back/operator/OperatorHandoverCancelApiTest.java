package com.back.operator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.back.common.error.ErrorCode;
import com.back.handover.api.HandoverDto;
import com.back.operator.api.OperatorDto;
import com.back.support.OperatorActionTestSupport;
import com.jayway.jsonpath.JsonPath;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 운영자의 진행 중인 인계 취소 (TEST_SPEC 10장 OPS-125~133, 정책 10.7 제4항, 5.4, 5.6, 이슈 #44).
 */
class OperatorHandoverCancelApiTest extends OperatorActionTestSupport {

    @Test
    @DisplayName("OPS-125: 인계자 차례인 H를 취소하면 204. CANCELED/OPERATOR_CANCELLED/canceled_by op1, 잠금 풀림, carol은 S 404, 운영 기록, bob·carol·alice에게 HANDOVER_CANCELLED")
    void cancelOngoingHandover() throws Exception {
        // 근거: 정책 10.7 제4항, 5.4 제3항·제4항, 11.1
        // given
        long h = startByBob();
        clearNotifications();

        // when
        cancelHandover(h).andExpect(status().isNoContent());

        // then
        assertThat(stateOf(h)).isEqualTo("CANCELED");
        assertThat(column(h, "cancel_reason")).isEqualTo("OPERATOR_CANCELLED");
        assertThat(longColumn(h, "canceled_by")).isEqualTo(op1);
        assertThat(instantColumn(h, "ended_at")).isEqualTo(clock.instant());
        assertThat(column(h, "rejection_reason")).isNull();
        uploadOne(s, null, "after.txt", "x".getBytes());
        assertThat(count("SELECT count(*) FROM drive_item WHERE space_id = ? AND name = 'after.txt'", s)).isEqualTo(1);
        get("/api/v1/spaces/" + s, CAROL).andExpect(status().isNotFound());
        assertOperationLog("HANDOVER_CANCELLED", "HANDOVER", h, REASON, op1);
        for (long party : List.of(bob, carol, alice)) {
            assertThat(notificationRows(party, "HANDOVER_CANCELLED")).as("당사자 %d", party).isEqualTo(1);
        }
    }

    @Test
    @DisplayName("OPS-126: 운영자가 취소한 H의 상세는 cancellation {reason: OPERATOR_CANCELLED, by: null, rejectionReason: null}, 목록은 cancelReason OPERATOR_CANCELLED. op1 이름·사유 없음")
    void operatorIsHiddenInHandoverRecord() throws Exception {
        // 근거: 정책 10.7 제8항, 5.6 제1항
        // given
        long h = startByBob();
        cancelHandover(h).andExpect(status().isNoContent());

        // when
        String detail = detailBody(ALICE, h);
        String list = get(handovers(s), ALICE).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();

        // then
        assertThat(JsonPath.<String>read(detail, "$.cancellation.reason")).isEqualTo("OPERATOR_CANCELLED");
        assertThat(JsonPath.<Object>read(detail, "$.cancellation.by")).isNull();
        assertThat(JsonPath.<Object>read(detail, "$.cancellation.rejectionReason")).isNull();
        assertThat(JsonPath.<Object>read(detail, "$.cancellation.at")).isNotNull();
        List<Map<String, Object>> rows = JsonPath.read(list, "$.content[?(@.id == " + h + ")]");
        assertThat(rows).hasSize(1);
        assertThat(rows.getFirst().get("status")).isEqualTo("CANCELED");
        assertThat(rows.getFirst().get("cancelReason")).isEqualTo("OPERATOR_CANCELLED");
        for (String body : List.of(detail, list)) {
            assertThat(body).doesNotContain("운영자1").doesNotContain(REASON);
        }
    }

    @Test
    @DisplayName("OPS-127: 인수자 차례인 H를 취소하면 204")
    void cancelReceiverTurn() throws Exception {
        // 근거: 정책 10.7 제4항
        // given
        long h = startByBob();
        signOk(BOB, h);

        // when / then
        cancelHandover(h).andExpect(status().isNoContent());
        assertThat(column(h, "cancel_reason")).isEqualTo("OPERATOR_CANCELLED");
    }

    @Test
    @DisplayName("OPS-127: 관리자 차례인 H를 취소하면 204")
    void cancelAdminTurn() throws Exception {
        // 근거: 정책 10.7 제4항
        // given
        long h = toAdminTurn();

        // when / then
        cancelHandover(h).andExpect(status().isNoContent());
        assertThat(column(h, "cancel_reason")).isEqualTo("OPERATOR_CANCELLED");
    }

    @Test
    @DisplayName("OPS-127: alice가 인수자이자 OWNER인 H의 관리자 차례를 취소하면 204, alice에게 알림 1개(중복 없음)")
    void cancelWhenOwnerIsReceiver() throws Exception {
        // 근거: 정책 11.1 제2항
        // given
        readyDocument();
        long h = startOk(BOB, s, ALICE);
        signOk(BOB, h);
        signOk(ALICE, h);
        assertThat(stateOf(h)).isEqualTo("ADMIN_TURN");
        clearNotifications();

        // when
        cancelHandover(h).andExpect(status().isNoContent());

        // then
        assertThat(notificationRows(alice, "HANDOVER_CANCELLED")).isEqualTo(1);
    }

    @Test
    @DisplayName("OPS-128: 완료된 H / 거부로 취소된 H는 409 HANDOVER_ENDED, 운영 기록 없음")
    void endedHandoversCannotBeCancelled() throws Exception {
        // 근거: 정책 10.7 제4항, 이슈 #44 "기한 지난 인계의 강제 취소"
        // given
        long completed = completeByBob();

        // when / then
        cancelHandover(completed).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("HANDOVER_ENDED"));

        // given: 새 담당자 carol의 인계를 거부로 취소
        readyDocument(CAROL, s);
        long rejected = startOk(CAROL, s, DAVE);
        rejectOk(CAROL, rejected);

        // when / then
        cancelHandover(rejected).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("HANDOVER_ENDED"));
        assertThat(column(rejected, "cancel_reason")).isEqualTo("REJECTED");
        assertThat(operationLogCount()).isZero();
    }

    @Test
    @DisplayName("OPS-128: 만료 정리까지 끝난 H(EXPIRED)는 409 HANDOVER_EXPIRED, 운영 기록 없음")
    void expiredHandoverCannotBeCancelled() throws Exception {
        // 근거: 이슈 #44 "409 검사 순서" C3 (이미 만료 정리된 행 포함)
        // given
        long h = startByBob();
        passExpiry();
        expiryJob.run();
        assertThat(column(h, "cancel_reason")).isEqualTo("EXPIRED");

        // when / then
        cancelHandover(h).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("HANDOVER_EXPIRED"));
        assertThat(operationLogCount()).isZero();
    }

    @Test
    @DisplayName("OPS-129: 기한 D − 1초에 취소하면 204")
    void cancelJustBeforeExpiry() throws Exception {
        // 근거: 정책 5.5 제4항, 10.7 제4항
        // given
        long h = startByBob();
        requestAt(expiresAt(h).minusSeconds(1));

        // when / then
        cancelHandover(h).andExpect(status().isNoContent());
        assertThat(column(h, "cancel_reason")).isEqualTo("OPERATOR_CANCELLED");
    }

    @Test
    @DisplayName("OPS-129: 기한 D 정각(정리 작업 전)에 취소하면 409 HANDOVER_EXPIRED이고 H 행은 바뀌지 않는다, 운영 기록 없음")
    void cancelAtExpiry() throws Exception {
        // 근거: 정책 5.5 제4항, 이슈 #44 (거부 API EXP-02와 같은 처리)
        // given
        long h = startByBob();
        requestAt(expiresAt(h));

        // when / then
        cancelHandover(h).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("HANDOVER_EXPIRED"));
        assertThat(stateOf(h)).isEqualTo("ASSIGNOR_TURN");
        assertThat(column(h, "cancel_reason")).isNull();
        assertThat(operationLogCount()).isZero();
    }

    @Test
    @DisplayName("OPS-130: 운영자가 취소한 뒤 bob은 같은 인수자로 인계를 다시 시작할 수 있다 (201)")
    void restartAfterOperatorCancel() throws Exception {
        // 근거: 정책 5.4 제5항
        // given
        long h = startByBob();
        cancelHandover(h).andExpect(status().isNoContent());

        // when / then
        start(BOB, s, CAROL).andExpect(status().isCreated());
    }

    @Test
    @DisplayName("OPS-131: 정지된 bob 차례인 H도 취소된다(204). bob 알림은 쌓이고 메일 할 일은 없다")
    void cancelSuspendedAssignorTurn() throws Exception {
        // 근거: 정책 10.8 제5항·제6항
        // given
        long h = startByBob();
        suspendRow(bob);
        clearNotifications();

        // when
        cancelHandover(h).andExpect(status().isNoContent());

        // then
        assertThat(notificationRows(bob, "HANDOVER_CANCELLED")).isEqualTo(1);
        assertThat(mailJobs(bob)).isZero();
    }

    @Test
    @DisplayName("OPS-132: 따로 삭제된 스페이스의 진행 중 인계는 404 NOT_FOUND")
    void handoverInArchivedSpaceIsNotFound() throws Exception {
        // 근거: 이슈 #44 "보관 중인 그룹·스페이스의 인계는 기존 잠금이 찾지 못해 404"
        // given: S2에서 인계를 시작한 뒤 S2 행을 삭제 상태로 바꾼다(진행 중 인계가 있으면 삭제 API로는 삭제할 수 없다)
        long h = startInS2();
        archiveSpaceRow(s2, clock.instant());

        // when / then
        cancelHandover(h).andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("NOT_FOUND"));
        assertThat(stateOf(h)).isEqualTo("ASSIGNOR_TURN");
    }

    @Test
    @DisplayName("OPS-133: 인수자 차례인 H에 운영자 취소와 carol의 거부가 동시에 오면 하나만 성공하고, 운영자가 이기면 carol 404 NOT_FOUND, carol이 이기면 운영자 409 HANDOVER_ENDED")
    void cancelRacingRejection() throws Exception {
        // 근거: 정책 6.7 잠금 순서(그룹 → 스페이스 → 인계), OPS-125, 이슈 #44, #53
        // given
        long h = startByBob();
        signOk(BOB, h);
        OperatorDto.ActionReq req = validReq();

        // when
        List<Outcome> outcomes = race(
                () -> as(op1, () -> { actionService.cancelHandover(op1, h, req); return "cancel"; }),
                () -> as(carol, () -> handoverService.reject(carol, h, new HandoverDto.RejectReq("보완 필요"))));

        // then
        assertThat(outcomes).filteredOn(Outcome::succeeded).hasSize(1);
        boolean operatorWon = outcomes.get(0).succeeded();
        // 운영자가 먼저 커밋하면 carol은 인수자 권한을 잃어 스페이스 읽기 검사에서 404가 된다(OPS-125)
        assertThat(outcomes).filteredOn(o -> !o.succeeded()).extracting(Outcome::error)
                .containsExactly(operatorWon ? ErrorCode.NOT_FOUND : ErrorCode.HANDOVER_ENDED);
        assertThat(column(h, "cancel_reason")).isEqualTo(operatorWon ? "OPERATOR_CANCELLED" : "REJECTED");
        assertThat(operationLogCount("HANDOVER_CANCELLED")).isEqualTo(operatorWon ? 1 : 0);
    }

    @Test
    @DisplayName("OPS-133: 운영자 취소 두 번이 동시에 오면 하나만 204, 나머지는 409 HANDOVER_ENDED, 운영 기록 1행")
    void concurrentOperatorCancels() throws Exception {
        // 근거: 이슈 #44 "잠금 순서"
        // given
        long h = startByBob();
        signOk(BOB, h);
        OperatorDto.ActionReq first = validReq();
        OperatorDto.ActionReq second = recoveryReq(0);

        // when
        List<Outcome> outcomes = race(
                () -> as(op1, () -> { actionService.cancelHandover(op1, h, first); return "ok"; }),
                () -> as(op1, () -> { actionService.cancelHandover(op1, h, second); return "ok"; }));

        // then
        assertThat(outcomes).filteredOn(Outcome::succeeded).hasSize(1);
        assertThat(outcomes).filteredOn(o -> !o.succeeded()).extracting(Outcome::error)
                .containsExactly(ErrorCode.HANDOVER_ENDED);
        assertThat(operationLogCount("HANDOVER_CANCELLED")).isEqualTo(1);
    }
}
