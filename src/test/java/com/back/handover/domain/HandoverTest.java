package com.back.handover.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.back.common.error.BusinessException;
import com.back.common.error.ErrorCode;
import com.back.handover.HandoverProperties;
import com.back.handover.domain.Handover.CancelReason;
import com.back.handover.domain.Handover.Status;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.MapConfigurationPropertySource;

/** 인계 상태 전이와 차례 판정 (정책 5.3, 5.4, 5.5). */
class HandoverTest {

    private static final long ALICE = 1L; // OWNER
    private static final long BOB = 2L; // 인계자
    private static final long CAROL = 3L; // 인수자
    private static final long DAVE = 4L;
    private static final Instant T = Instant.parse("2026-12-01T00:00:00Z");
    private static final Duration EXPIRY = Duration.ofDays(14);

    private static Handover started() {
        return Handover.start(10L, 1L, BOB, CAROL, "{}", T, EXPIRY);
    }

    private static Handover receiverTurn() {
        Handover handover = started();
        handover.sign(BOB, ALICE, T.plusSeconds(10));
        return handover;
    }

    private static Handover adminTurn() {
        Handover handover = receiverTurn();
        handover.sign(CAROL, ALICE, T.plusSeconds(20));
        return handover;
    }

    private static void assertError(ThrowingCallable call, ErrorCode code) {
        assertThatThrownBy(call).isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode()).isEqualTo(code);
    }

    @Test
    @DisplayName("시작: ASSIGNOR_TURN, 기한 = 시작 + 기한 설정, 진행 중 인수자는 인수자")
    void start() {
        Handover handover = started();

        assertThat(handover.getStatus()).isEqualTo(Status.ASSIGNOR_TURN);
        assertThat(handover.getStartedAt()).isEqualTo(T);
        assertThat(handover.getExpiresAt()).isEqualTo(T.plus(EXPIRY));
        assertThat(handover.getOngoingReceiverId()).isEqualTo(CAROL);
    }

    @Test
    @DisplayName("HO-10: ASSIGNOR_TURN에서 bob이 서명하면 RECEIVER_TURN, assignorSignedAt 기록")
    void assignorSigns() {
        Handover handover = started();

        handover.sign(BOB, ALICE, T.plusSeconds(10));

        assertThat(handover.getStatus()).isEqualTo(Status.RECEIVER_TURN);
        assertThat(handover.getAssignorSignedAt()).isEqualTo(T.plusSeconds(10));
    }

    @Test
    @DisplayName("HO-11: RECEIVER_TURN에서 carol이 서명하면 ADMIN_TURN")
    void receiverSigns() {
        Handover handover = receiverTurn();

        handover.sign(CAROL, ALICE, T.plusSeconds(20));

        assertThat(handover.getStatus()).isEqualTo(Status.ADMIN_TURN);
        assertThat(handover.getReceiverSignedAt()).isEqualTo(T.plusSeconds(20));
    }

    @Test
    @DisplayName("ST-01: 정상 서명 3번이면 ASSIGNOR_TURN → RECEIVER_TURN → ADMIN_TURN → COMPLETED, 관리자 서명자와 종료 시각 기록")
    void fullFlow() {
        Handover handover = adminTurn();

        handover.sign(ALICE, ALICE, T.plusSeconds(30));

        assertThat(handover.getStatus()).isEqualTo(Status.COMPLETED);
        assertThat(handover.getAdminSignerId()).isEqualTo(ALICE);
        assertThat(handover.getAdminSignedAt()).isEqualTo(T.plusSeconds(30));
        assertThat(handover.getEndedAt()).isEqualTo(T.plusSeconds(30));
        assertThat(handover.getOngoingReceiverId()).isNull();
    }

    @Test
    @DisplayName("HO-13: ASSIGNOR_TURN에서 carol이 서명하면 409 HANDOVER_NOT_YOUR_TURN, 변화 없음")
    void receiverBeforeTurn() {
        Handover handover = started();

        assertError(() -> handover.sign(CAROL, ALICE, T.plusSeconds(10)), ErrorCode.HANDOVER_NOT_YOUR_TURN);

        assertThat(handover.getStatus()).isEqualTo(Status.ASSIGNOR_TURN);
        assertThat(handover.getAssignorSignedAt()).isNull();
    }

    @Test
    @DisplayName("HO-13a: RECEIVER_TURN에서 bob이 다시 서명 / alice 서명은 둘 다 409 HANDOVER_NOT_YOUR_TURN")
    void notYourTurnAtReceiverTurn() {
        Handover handover = receiverTurn();

        assertError(() -> handover.sign(BOB, ALICE, T.plusSeconds(20)), ErrorCode.HANDOVER_NOT_YOUR_TURN);
        assertError(() -> handover.sign(ALICE, ALICE, T.plusSeconds(20)), ErrorCode.HANDOVER_NOT_YOUR_TURN);
        assertThat(handover.getStatus()).isEqualTo(Status.RECEIVER_TURN);
    }

    @Test
    @DisplayName("관리자 차례에는 지금의 OWNER만 서명한다. 시작 때의 OWNER라도 지금 OWNER가 아니면 차례가 아니다 (정책 5.3 제6항)")
    void adminTurnUsesCurrentOwner() {
        Handover handover = adminTurn();

        assertError(() -> handover.sign(ALICE, DAVE, T.plusSeconds(30)), ErrorCode.HANDOVER_NOT_YOUR_TURN);
        handover.sign(DAVE, DAVE, T.plusSeconds(30));

        assertThat(handover.getAdminSignerId()).isEqualTo(DAVE);
    }

    @Test
    @DisplayName("HO-15: COMPLETED에 서명하면 409 HANDOVER_ENDED \"이미 완료된 인계입니다.\"")
    void signCompleted() {
        Handover handover = adminTurn();
        handover.sign(ALICE, ALICE, T.plusSeconds(30));

        assertThatThrownBy(() -> handover.sign(ALICE, ALICE, T.plusSeconds(40)))
                .isInstanceOf(BusinessException.class)
                .hasMessage("이미 완료된 인계입니다.")
                .extracting(e -> ((BusinessException) e).getErrorCode()).isEqualTo(ErrorCode.HANDOVER_ENDED);
    }

    @Test
    @DisplayName("HO-16: CANCELED에 서명하면 409 HANDOVER_ENDED \"이미 취소된 인계입니다. ...\"")
    void signCanceled() {
        Handover handover = started();
        handover.reject(BOB, ALICE, "보완", T.plusSeconds(10));

        assertThatThrownBy(() -> handover.sign(CAROL, ALICE, T.plusSeconds(20)))
                .isInstanceOf(BusinessException.class)
                .hasMessageStartingWith("이미 취소된 인계입니다.")
                .extracting(e -> ((BusinessException) e).getErrorCode()).isEqualTo(ErrorCode.HANDOVER_ENDED);
    }

    @Test
    @DisplayName("HO-25: ASSIGNOR_TURN에서 carol이 거부하면 409 HANDOVER_NOT_YOUR_TURN, 변화 없음")
    void receiverRejectsBeforeTurn() {
        Handover handover = started();

        assertError(() -> handover.reject(CAROL, ALICE, "싫음", T.plusSeconds(10)), ErrorCode.HANDOVER_NOT_YOUR_TURN);

        assertThat(handover.getStatus()).isEqualTo(Status.ASSIGNOR_TURN);
        assertThat(handover.getCancelReason()).isNull();
    }

    @Test
    @DisplayName("HO-26: RECEIVER_TURN(bob 서명함)에서 bob이 거부하면 409 HANDOVER_NOT_YOUR_TURN. 인계자는 자기 서명 뒤 취소할 수 없다")
    void assignorCannotRejectAfterSigning() {
        Handover handover = receiverTurn();

        assertError(() -> handover.reject(BOB, ALICE, "취소", T.plusSeconds(20)), ErrorCode.HANDOVER_NOT_YOUR_TURN);
        assertThat(handover.getStatus()).isEqualTo(Status.RECEIVER_TURN);
    }

    @Test
    @DisplayName("거부: CANCELED, REJECTED, 거부자·사유·시각 기록, 진행 중 인수자 비움 (정책 5.4)")
    void reject() {
        Handover handover = receiverTurn();

        handover.reject(CAROL, ALICE, "문서 부족", T.plusSeconds(20));

        assertThat(handover.getStatus()).isEqualTo(Status.CANCELED);
        assertThat(handover.getCancelReason()).isEqualTo(CancelReason.REJECTED);
        assertThat(handover.getCanceledBy()).isEqualTo(CAROL);
        assertThat(handover.getRejectionReason()).isEqualTo("문서 부족");
        assertThat(handover.getEndedAt()).isEqualTo(T.plusSeconds(20));
        assertThat(handover.getOngoingReceiverId()).isNull();
    }

    @Test
    @DisplayName("ST-02: 각 단계에서 cancelByForcedReassignment는 CANCELED, FORCED_REASSIGNMENT, canceledBy=실행자")
    void forcedReassignmentAtEachStep() {
        for (Handover handover : new Handover[] {started(), receiverTurn(), adminTurn()}) {
            handover.cancelByForcedReassignment(ALICE, T.plusSeconds(40));

            assertThat(handover.getStatus()).isEqualTo(Status.CANCELED);
            assertThat(handover.getCancelReason()).isEqualTo(CancelReason.FORCED_REASSIGNMENT);
            assertThat(handover.getCanceledBy()).isEqualTo(ALICE);
            assertThat(handover.getEndedAt()).isEqualTo(T.plusSeconds(40));
            assertThat(handover.getOngoingReceiverId()).isNull();
        }
    }

    @Test
    @DisplayName("ST-03: 끝난 인계에 cancelByForcedReassignment는 예외, expire는 변화 없음")
    void endedHandover() {
        Handover completed = adminTurn();
        completed.sign(ALICE, ALICE, T.plusSeconds(30));
        Handover rejected = started();
        rejected.reject(BOB, ALICE, "보완", T.plusSeconds(10));

        assertThatThrownBy(() -> completed.cancelByForcedReassignment(ALICE, T.plusSeconds(40)))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> rejected.cancelByForcedReassignment(ALICE, T.plusSeconds(40)))
                .isInstanceOf(IllegalStateException.class);

        assertThat(completed.expire(T.plus(EXPIRY))).isFalse();
        assertThat(rejected.expire(T.plus(EXPIRY))).isFalse();
        assertThat(completed.getStatus()).isEqualTo(Status.COMPLETED);
        assertThat(rejected.getCancelReason()).isEqualTo(CancelReason.REJECTED);
        assertThat(rejected.getEndedAt()).isEqualTo(T.plusSeconds(10));
    }

    @Test
    @DisplayName("ST-04: isOngoing(now)는 서명 단계이고 now < expiresAt이면 true / now = expiresAt이면 false / 끝난 상태면 false")
    void isOngoing() {
        Handover handover = receiverTurn();
        Handover rejected = started();
        rejected.reject(BOB, ALICE, "보완", T.plusSeconds(10));

        assertThat(handover.isOngoing(T.plus(EXPIRY).minusSeconds(1))).isTrue();
        assertThat(handover.isOngoing(T.plus(EXPIRY))).isFalse();
        assertThat(rejected.isOngoing(T.plusSeconds(20))).isFalse();
    }

    @Test
    @DisplayName("expire: 기한이 지난 서명 단계 행은 CANCELED·EXPIRED, canceledBy 없음, endedAt = expiresAt. 기한 전이면 변화 없음")
    void expire() {
        Handover early = started();
        assertThat(early.expire(T.plus(EXPIRY).minusSeconds(1))).isFalse();
        assertThat(early.getStatus()).isEqualTo(Status.ASSIGNOR_TURN);

        Handover handover = receiverTurn();
        assertThat(handover.expire(T.plus(EXPIRY).plusSeconds(3600))).isTrue();

        assertThat(handover.getStatus()).isEqualTo(Status.CANCELED);
        assertThat(handover.getCancelReason()).isEqualTo(CancelReason.EXPIRED);
        assertThat(handover.getCanceledBy()).isNull();
        assertThat(handover.getEndedAt()).isEqualTo(T.plus(EXPIRY));
        assertThat(handover.getOngoingReceiverId()).isNull();
        assertThat(handover.expire(T.plus(EXPIRY).plusSeconds(7200))).isFalse();
    }

    @Test
    @DisplayName("EXP-02(단위): 기한이 지난 인계에 서명·거부하면 409 HANDOVER_EXPIRED, 서명 기록 변화 없음")
    void signAfterExpiry() {
        Handover handover = started();

        assertError(() -> handover.sign(BOB, ALICE, T.plus(EXPIRY)), ErrorCode.HANDOVER_EXPIRED);
        assertError(() -> handover.reject(BOB, ALICE, "보완", T.plus(EXPIRY)), ErrorCode.HANDOVER_EXPIRED);
        assertThat(handover.getAssignorSignedAt()).isNull();
        assertThat(handover.getStatus()).isEqualTo(Status.ASSIGNOR_TURN);
    }

    @Test
    @DisplayName("EXP-01(단위): 기한 1초 전에는 서명할 수 있다")
    void signJustBeforeExpiry() {
        Handover handover = started();

        handover.sign(BOB, ALICE, T.plus(EXPIRY).minusSeconds(1));

        assertThat(handover.getStatus()).isEqualTo(Status.RECEIVER_TURN);
    }

    @Test
    @DisplayName("EXP-06: RECEIVER_TURN까지 서명해도 expiresAt은 그대로다 (서명으로 늘지 않음)")
    void signingDoesNotExtend() {
        Handover handover = receiverTurn();

        assertThat(handover.getExpiresAt()).isEqualTo(T.plus(EXPIRY));
    }

    @Test
    @DisplayName("HO-17(단위): 관리자가 인계자를 겸해도 인계자 서명 한 번으로 관리자 단계까지 넘어가지 않는다")
    void ownerAsAssignorSignsEachStep() {
        Handover handover = Handover.start(10L, 1L, ALICE, DAVE, "{}", T, EXPIRY);

        handover.sign(ALICE, ALICE, T.plusSeconds(10));
        assertThat(handover.getStatus()).isEqualTo(Status.RECEIVER_TURN);
        assertError(() -> handover.sign(ALICE, ALICE, T.plusSeconds(11)), ErrorCode.HANDOVER_NOT_YOUR_TURN);

        handover.sign(DAVE, ALICE, T.plusSeconds(20));
        handover.sign(ALICE, ALICE, T.plusSeconds(30));
        assertThat(handover.getStatus()).isEqualTo(Status.COMPLETED);
    }

    @Test
    @DisplayName("HO-17a(단위): 관리자가 인수자를 겸하면 RECEIVER_TURN과 ADMIN_TURN에서 각각 서명한다")
    void ownerAsReceiverSignsEachStep() {
        Handover handover = Handover.start(10L, 1L, BOB, ALICE, "{}", T, EXPIRY);
        handover.sign(BOB, ALICE, T.plusSeconds(10));

        handover.sign(ALICE, ALICE, T.plusSeconds(20));
        assertThat(handover.getStatus()).isEqualTo(Status.ADMIN_TURN);
        handover.sign(ALICE, ALICE, T.plusSeconds(30));

        assertThat(handover.getStatus()).isEqualTo(Status.COMPLETED);
        assertThat(handover.getAdminSignerId()).isEqualTo(ALICE);
    }

    @Nested
    @DisplayName("EXP-10: 기한 설정")
    class ExpirySetting {

        @Test
        @DisplayName("app.handover.expiry=P1D이면 기한은 시작 + 1일, 값이 없으면 14일")
        void configuredExpiry() {
            HandoverProperties oneDay = new Binder(new MapConfigurationPropertySource(
                    Map.of("app.handover.expiry", "P1D"))).bind("app.handover", HandoverProperties.class).get();
            HandoverProperties defaults = new HandoverProperties(null);

            Handover handover = Handover.start(10L, 1L, BOB, CAROL, "{}", T, oneDay.expiry());

            assertThat(handover.getExpiresAt()).isEqualTo(T.plus(Duration.ofDays(1)));
            assertThat(defaults.expiry()).isEqualTo(Duration.ofDays(14));
        }
    }
}
