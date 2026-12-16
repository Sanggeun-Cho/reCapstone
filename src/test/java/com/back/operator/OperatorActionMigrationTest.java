package com.back.operator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.catchThrowable;

import com.back.support.OperatorActionTestSupport;
import java.sql.Timestamp;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;

/**
 * V10 마이그레이션의 제약 (TEST_SPEC 10장 OPS-168·169, 이슈 #44 "마이그레이션").
 * 인계 행을 손으로 만들기 어려워 실제로 시작한 인계 행을 취소 상태로 바꿔 CHECK를 확인한다.
 */
class OperatorActionMigrationTest extends OperatorActionTestSupport {

    private static final List<String> NEW_ACTIONS = List.of("GROUP_RESTORED", "SPACE_RESTORED", "HANDOVER_CANCELLED",
            "ASSIGNEE_CHANGED", "TWO_FACTOR_RESET", "USER_SUSPENDED", "USER_UNSUSPENDED");
    private static final List<String> NEW_NOTIFICATION_TYPES = List.of("GROUP_RESTORED", "SPACE_RESTORED",
            "ASSIGNEE_CHANGED_BY_OPERATOR", "ASSIGNEE_SUSPENDED");

    private void cancelRow(long handoverId, String reason, String rejectionReason) {
        jdbcTemplate.update("""
                UPDATE handover SET status = 'CANCELED', ongoing_receiver_id = NULL, ended_at = ?, cancel_reason = ?, rejection_reason = ?
                WHERE id = ?""", Timestamp.from(clock.instant()), reason, rejectionReason, handoverId);
    }

    @Test
    @DisplayName("OPS-168: V10까지 적용되고, cancel_reason에 OPERATOR_CANCELLED를 쓸 수 있으며 모르는 값은 CHECK 위반")
    void cancelReasonAcceptsOperatorCancelled() throws Exception {
        // 근거: 이슈 #44 마이그레이션 (ck_handover_cancel_reason)
        // given
        assertThat(count("SELECT count(*) FROM flyway_schema_history WHERE version = '10' AND success")).isEqualTo(1);
        long h = startByBob();

        // when / then
        assertThat(catchThrowable(() -> cancelRow(h, "UNKNOWN_REASON", null)))
                .isInstanceOf(DataIntegrityViolationException.class).hasMessageContaining("ck_handover_cancel_reason");
        assertThatCode(() -> cancelRow(h, "OPERATOR_CANCELLED", null)).doesNotThrowAnyException();
        assertThat(column(h, "cancel_reason")).isEqualTo("OPERATOR_CANCELLED");
    }

    @Test
    @DisplayName("OPS-168: operation_log.action에 새 작업 7개를 쓸 수 있다")
    void operationLogAcceptsNewActions() {
        // 근거: 이슈 #44 마이그레이션 (ck_operation_log_action)
        for (String action : NEW_ACTIONS) {
            // when / then
            assertThatCode(() -> jdbcTemplate.update("""
                    INSERT INTO operation_log (operator_id, action, target_type, target_id, reason, occurred_at)
                    VALUES (?, ?, 'USER', ?, '테스트', ?)""", op1, action, bob, Timestamp.from(clock.instant())))
                    .as(action).doesNotThrowAnyException();
        }
        assertThat(operationLogCount()).isEqualTo(NEW_ACTIONS.size());
    }

    @Test
    @DisplayName("OPS-168: notification.type에 새 종류 4개를 쓸 수 있고 모르는 값은 CHECK 위반")
    void notificationAcceptsNewTypes() {
        // 근거: 이슈 #44 마이그레이션 (ck_notification_type, V9 최종 목록에 더함)
        for (String type : NEW_NOTIFICATION_TYPES) {
            // when / then
            assertThatCode(() -> insertNotification(alice, type, op1, g, s, null, null, "SPACE", clock.instant()))
                    .as(type).doesNotThrowAnyException();
        }
        assertThat(catchThrowable(
                () -> insertNotification(alice, "UNKNOWN_TYPE", op1, g, s, null, null, "SPACE", clock.instant())))
                .isInstanceOf(DataIntegrityViolationException.class).hasMessageContaining("ck_notification_type");
    }

    @Test
    @DisplayName("OPS-169: cancel_reason = OPERATOR_CANCELLED인데 rejection_reason이 있으면 ck_handover_rejection 위반")
    void operatorCancelHasNoRejectionReason() throws Exception {
        // 근거: 이슈 #44 마이그레이션 (ck_handover_rejection은 그대로: 거부만 사유 문장)
        // given
        long h = startByBob();

        // when
        Throwable thrown = catchThrowable(() -> cancelRow(h, "OPERATOR_CANCELLED", "운영 사유"));

        // then
        assertThat(thrown).isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("ck_handover_rejection");
    }
}
