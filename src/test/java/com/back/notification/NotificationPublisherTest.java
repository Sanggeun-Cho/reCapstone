package com.back.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.back.notification.application.NotificationCommand;
import com.back.notification.domain.NotificationTarget;
import com.back.notification.domain.NotificationType;
import com.back.support.NotificationTestSupport;
import com.back.user.domain.User;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.IllegalTransactionStateException;

/**
 * 발행 지점 {@code NotificationPublisher} (DESIGN_REVIEW.md 6.17, TEST_SPEC 11.6). S8-b의 운영자 조치 알림도 이 지점을 쓴다.
 */
class NotificationPublisherTest extends NotificationTestSupport {

    private NotificationCommand assignedTo(long recipientId, Long actorId) {
        return new NotificationCommand(recipientId, NotificationType.ASSIGNED, actorId, g, s, null, null,
                NotificationTarget.SPACE);
    }

    private void publishInTransaction(NotificationCommand command) {
        transactionTemplate.executeWithoutResult(status -> publisher.publish(command));
    }

    @Test
    @DisplayName("NTF-60: 트랜잭션 밖에서 부르면 IllegalTransactionStateException(MANDATORY), 행 0건")
    void requiresTransaction() {
        assertThatThrownBy(() -> publisher.publish(assignedTo(bob, alice)))
                .isInstanceOf(IllegalTransactionStateException.class);

        assertThat(allNotificationRows()).isZero();
    }

    @Test
    @DisplayName("NTF-61: 탈퇴한 이용자 / 인증 대기 이용자 / 운영자를 받는 사람으로 발행하면 행 0건(예외 아님)")
    void inactiveRecipients() throws Exception {
        withdraw(MALLORY).andExpect(status().is2xxSuccessful());
        long pending = userRepository.saveAndFlush(User.pending(User.normalizeEmail("pending@example.com"),
                passwordEncoder.encode(PASSWORD), "대기", null)).getId();

        publishInTransaction(assignedTo(mallory, alice));
        publishInTransaction(assignedTo(pending, alice));
        long operator = createUser("op@example.com", "운영", null);
        jdbcTemplate.update("UPDATE users SET role = 'OPERATOR' WHERE id = ?", operator);
        publishInTransaction(assignedTo(operator, alice));

        assertThat(allNotificationRows()).isZero();
    }

    @Test
    @DisplayName("NTF-61a: 없는 사용자 id / 받는 사람 = 행위자로 발행하면 행 0건(예외 아님)")
    void unknownOrSelf() {
        publishInTransaction(assignedTo(999_999L, alice));
        publishInTransaction(assignedTo(alice, alice));

        assertThat(allNotificationRows()).isZero();
    }

    @Test
    @DisplayName("NTF-62: 발행한 트랜잭션이 롤백되면 알림·메일 할 일 0건, 메일 0통")
    void rolledBackWithBusinessTransaction() throws Exception {
        long h = startByBob();
        clearNotifications();

        transactionTemplate.executeWithoutResult(status -> {
            publisher.publish(new NotificationCommand(carol, NotificationType.SIGNATURE_TURN, bob, g, s, h, null,
                    NotificationTarget.HANDOVER));
            status.setRollbackOnly();
        });
        drainMail();

        assertThat(allNotificationRows()).isZero();
        assertThat(allMailJobs()).isZero();
        assertThat(mailsTo(CAROL)).isEmpty();
    }

    @Test
    @DisplayName("NTF-61 (대조): 활성 이용자에게 트랜잭션 안에서 발행하면 1건, 메일 종류면 메일 할 일도 1건")
    void activeRecipient() throws Exception {
        long h = startByBob();
        clearNotifications();

        publishInTransaction(new NotificationCommand(carol, NotificationType.SIGNATURE_TURN, bob, g, s, h, null,
                NotificationTarget.HANDOVER));

        assertThat(notificationRows(carol, "SIGNATURE_TURN")).isOne();
        assertThat(mailJobs(carol)).isOne();
    }
}
