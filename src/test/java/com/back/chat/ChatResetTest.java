package com.back.chat;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.back.support.ChatTestSupport;
import com.back.user.application.UserService;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * 담당자가 바뀔 때의 리셋과 90일 보관 (정책 6.3 제2항·제3항, 7.9).
 */
class ChatResetTest extends ChatTestSupport {

    private static final Duration KEEP = Duration.ofDays(90);

    @Autowired
    UserService userService;

    @Test
    @DisplayName("RST-01: 인계 완료(bob → carol)면 bob의 기록 3건에 deleted_at, carol의 기록 조회는 빈 목록, bob은 S 404")
    void resetOnHandoverCompletion() throws Exception {
        threeMessagesOfBob();

        completeByBob();

        assertThat(resetMessagesOf(s, bob)).isEqualTo(3);
        assertThat(liveMessagesOf(s, bob)).isZero();
        assertThat((List<?>) read(historyBody(CAROL, s, null), "$.items")).isEmpty();
        get(messages(s), BOB).andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("RST-02: 인계 완료 트랜잭션이 롤백되면(HO-12a: 문서 고정 실패) bob의 기록은 리셋되지 않는다")
    void noResetWhenCompletionRollsBack() throws Exception {
        long id = toAdminTurn();
        threeMessagesOfBob();

        withFailingUpdate("handover_document", "NEW.status = 'FROZEN'",
                () -> sign(ALICE, id).andExpect(status().is5xxServerError()));

        assertThat(liveMessagesOf(s, bob)).isEqualTo(3);
        assertThat(assigneeOf(s)).isEqualTo(bob);
    }

    @Test
    @DisplayName("RST-02: 리셋이 실패하면 인계 완료도 함께 롤백된다 (같은 트랜잭션)")
    void completionRollsBackWhenResetFails() throws Exception {
        long id = toAdminTurn();
        threeMessagesOfBob();

        withFailingUpdate("chat_message", "NEW.deleted_at IS NOT NULL",
                () -> sign(ALICE, id).andExpect(status().is5xxServerError()));

        assertThat(stateOf(id)).isEqualTo("ADMIN_TURN");
        assertThat(assigneeOf(s)).isEqualTo(bob);
        assertThat(liveMessagesOf(s, bob)).isEqualTo(3);
    }

    @Test
    @DisplayName("RST-03: 긴급 재지정(새 담당자 dave)이면 bob의 기록이 리셋된다")
    void resetOnForcedReassignment() throws Exception {
        threeMessagesOfBob();

        forceReassignTo(dave);

        assertThat(resetMessagesOf(s, bob)).isEqualTo(3);
        assertThat((List<?>) read(historyBody(DAVE, s, null), "$.items")).isEmpty();
    }

    @Test
    @DisplayName("RST-03: 긴급 재지정(담당자 비움)이어도 bob의 기록이 리셋된다")
    void resetOnForcedUnassignment() throws Exception {
        threeMessagesOfBob();

        forceReassignTo(null);

        assertThat(resetMessagesOf(s, bob)).isEqualTo(3);
    }

    @Test
    @DisplayName("RST-04: 리셋된 지 90일−1초면 영구 삭제 작업이 남기고, 90일이면 실제로 지운다")
    void deletedAfterNinetyDays() {
        Instant now = clock.instant();
        long kept = insertMessage(s, bob, "남는 기록", "답", now.minus(Duration.ofDays(100)),
                now.minus(KEEP).plusSeconds(1));
        long removed = insertMessage(s, bob, "지울 기록", "답", now.minus(Duration.ofDays(100)), now.minus(KEEP));

        purgeService.purgeExpired();

        assertThat(count("SELECT count(*) FROM chat_message WHERE id = ?", kept)).isOne();
        assertThat(count("SELECT count(*) FROM chat_message WHERE id = ?", removed)).isZero();
    }

    @Test
    @DisplayName("RST-05: 리셋된 bob의 기록은 bob이 탈퇴해도 남는다 (90일 보관 유지)")
    void keptAfterWithdrawal() throws Exception {
        threeMessagesOfBob();
        completeByBob();

        as(bob, () -> {
            userService.withdraw(bob, PASSWORD, null);
            return null;
        });
        purgeService.purgeExpired();

        assertThat(count("SELECT count(*) FROM users WHERE id = ? AND deleted_at IS NOT NULL", bob)).isOne();
        assertThat(resetMessagesOf(s, bob)).isEqualTo(3);
    }

    @Test
    @DisplayName("RST-06: 리셋되지 않은 기록은 오래되어도 영구 삭제 작업이 지우지 않는다")
    void liveHistoryNotPurged() {
        Instant now = clock.instant();
        insertMessage(s, bob, "오래된 기록", "답", now.minus(Duration.ofDays(400)), null);
        long expiredReset = insertMessage(s, bob, "리셋된 오래된 기록", "답", now.minus(Duration.ofDays(400)),
                now.minus(KEEP));

        purgeService.purgeExpired();

        assertThat(liveMessagesOf(s, bob)).isOne();
        assertThat(count("SELECT count(*) FROM chat_message WHERE id = ?", expiredReset))
                .as("같은 실행에서 90일 지난 리셋 기록은 지워진다 (영구 삭제 작업이 실제로 돌았다는 대조)").isZero();
    }

    @Test
    @DisplayName("RST-07: 인계를 거부(취소)하면 담당자가 그대로이므로 리셋하지 않는다")
    void noResetOnRejection() throws Exception {
        long id = startByBob();
        threeMessagesOfBob();
        signOk(BOB, id);

        rejectOk(CAROL, id);

        assertThat(stateOf(id)).as("거부가 실제로 됐다").isEqualTo("CANCELED");
        assertThat(column(id, "cancel_reason")).isEqualTo("REJECTED");
        assertThat(assigneeOf(s)).as("담당자는 그대로").isEqualTo(bob);
        assertThat(liveMessagesOf(s, bob)).isEqualTo(3);
    }

    @Test
    @DisplayName("RST-08: 모델이 답변을 만드는 동안 긴급 재지정(새 담당자 dave)되면 bob의 질문은 404이고 기록이 남지 않는다")
    void reassignedDuringModelCall() throws Exception {
        uploadAndEmbed("a.txt", "회의실 예약은 총무팀에 요청한다");
        chatModel.duringCall(() -> {
            // 다른 요청(OWNER의 긴급 재지정)이 모델 호출 중에 끝난다
            Thread other = Thread.ofPlatform().start(() -> forceReassignTo(dave));
            try {
                other.join();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        });

        ask(BOB, s, "회의실은 어떻게 예약해?").andExpect(status().isNotFound());

        assertThat(chatModel.calls()).as("모델 호출 중에 재지정됐다").isEqualTo(1);
        assertThat(assigneeOf(s)).isEqualTo(dave);
        assertThat(messagesOf(s, bob)).as("리셋된 행으로도 남지 않는다").isZero();
        assertThat((List<?>) read(historyBody(DAVE, s, null), "$.items")).isEmpty();
    }

    private void threeMessagesOfBob() {
        for (int i = 1; i <= 3; i++) {
            insertMessage(s, bob, "질문" + i, "답변" + i);
        }
    }
}
