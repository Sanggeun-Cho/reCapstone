package com.back.operator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.back.auth.api.AuthDto;
import com.back.group.api.GroupDto;
import com.back.operator.application.OperationRecorder;
import com.back.operator.domain.OperationAction;
import com.back.operator.domain.OperationTarget;
import com.back.space.api.SpaceDto;
import com.back.space.application.SpaceDeletionService;
import com.back.support.OperatorTestSupport;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.IllegalTransactionStateException;

/**
 * 운영 기록 (TEST_SPEC OPS-61~65, 정책 10.4). OPS-60은 {@code AppendOnlyTriggerTest}에 있다.
 */
class OperationLogTest extends OperatorTestSupport {

    private static final AuthDto.ReauthReq REAUTH_REQ = new AuthDto.ReauthReq(PASSWORD, null);

    @Autowired
    OperationRecorder recorder;

    @Autowired
    SpaceDeletionService deletionService;

    @Test
    @DisplayName("OPS-61: 사유가 공백 문자(스페이스, 탭·줄바꿈)뿐인 행은 DB CHECK가 거부한다")
    void blankReasonRejected() {
        for (String reason : List.of("   ", "\t\n")) {
            assertThatThrownBy(() -> jdbcTemplate.update("""
                    INSERT INTO operation_log (operator_id, action, target_type, target_id, reason, occurred_at)
                    VALUES (?, 'OPERATOR_ADDED', 'USER', ?, ?, now())""", op1, op0, reason))
                    .as(reason.replace("\t", "\\t").replace("\n", "\\n"))
                    .isInstanceOf(DataIntegrityViolationException.class);
        }
        assertThat(operationLogCount()).isZero();
    }

    @Test
    @DisplayName("OPS-62: 트랜잭션 밖에서 운영 기록을 남기려 하면 IllegalTransactionStateException이고 행이 없다")
    void recorderRequiresTransaction() {
        assertThatThrownBy(() -> recorder.record(op1, OperationAction.OPERATOR_ADDED, OperationTarget.user(op0), "사유"))
                .isInstanceOf(IllegalTransactionStateException.class);
        assertThat(operationLogCount()).isZero();
    }

    @Test
    @DisplayName("OPS-63: 영구 삭제 작업은 1년(365일)이 된 운영 기록을 지우고 1초 덜 된 기록은 남긴다")
    void expiredLogsPurged() {
        Instant now = clock.instant();
        insertOperationLog(op1, "USER", 101, now.minus(Duration.ofDays(365)));
        insertOperationLog(op1, "USER", 102, now.minus(Duration.ofDays(365)).plusSeconds(1));

        purgeService.purgeExpired();

        assertThat(jdbcTemplate.queryForList("SELECT target_id FROM operation_log", Long.class)).containsExactly(102L);
    }

    @Test
    @DisplayName("OPS-64: 대상 그룹·스페이스가 영구 삭제되어도 운영 기록은 대상 번호 그대로 남는다")
    void logsSurviveTargetPurge() {
        long g2 = createGroup(alice, "G2");
        transactionTemplate.executeWithoutResult(status -> {
            recorder.record(op1, OperationAction.OPERATOR_ADDED, OperationTarget.group(g2), "그룹 대상");
            recorder.record(op1, OperationAction.OPERATOR_ADDED, OperationTarget.space(s), "스페이스 대상");
        });
        as(alice, () -> {
            groupService.delete(alice, g2, new GroupDto.DeleteReq("G2", REAUTH_REQ));
            return null;
        });
        as(alice, () -> deletionService.request(alice, s, new SpaceDto.DeletionReq(REAUTH_REQ)));
        as(bob, () -> {
            deletionService.approve(bob, s, new SpaceDto.DeletionReq(REAUTH_REQ));
            return null;
        });
        clock.advance(Duration.ofDays(30));

        purgeService.purgeExpired();

        assertThat(count("SELECT count(*) FROM groups WHERE id = ?", g2)).isZero();
        assertThat(count("SELECT count(*) FROM space WHERE id = ?", s)).isZero();
        assertThat(count("SELECT count(*) FROM operation_log WHERE target_type = 'GROUP' AND target_id = ?", g2)).isOne();
        assertThat(count("SELECT count(*) FROM operation_log WHERE target_type = 'SPACE' AND target_id = ?", s)).isOne();
    }

    @Test
    @DisplayName("OPS-65: 운영 기록이 있는 운영자 계정은 같은 날 영구 삭제 작업을 돌려도 그대로다")
    void operatorUntouchedByPurge() {
        insertOperationLog(op1, "USER", op0, clock.instant());

        purgeService.purgeExpired();

        assertThat(operationLogCount()).isOne();
        assertThat(userIdByEmail(OP1)).isEqualTo(op1);
    }
}
