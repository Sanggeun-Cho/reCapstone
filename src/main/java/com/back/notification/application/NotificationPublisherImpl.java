package com.back.notification.application;

import com.back.notification.domain.Notification;
import com.back.notification.domain.NotificationMail;
import com.back.notification.domain.NotificationMailRepository;
import com.back.notification.domain.NotificationRepository;
import java.time.Clock;
import java.time.Instant;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * 업무 변경과 알림이 함께 커밋되거나 함께 롤백되도록 부르는 쪽의 트랜잭션을 요구한다.
 * 메일 종류면 같은 트랜잭션에 메일 할 일을 쓰고(아웃박스), 커밋 뒤에 메일 처리기를 깨운다.
 */
@Service
@RequiredArgsConstructor
@Transactional(propagation = Propagation.MANDATORY)
public class NotificationPublisherImpl implements NotificationPublisher {

    private final NotificationRepository notificationRepository;
    private final NotificationMailRepository mailRepository;
    private final NotificationRecipients recipients;
    private final NotificationMailWorkerTrigger trigger;
    private final Clock clock;

    @Override
    public void publish(NotificationCommand command) {
        long recipientId = command.recipientId();
        // 자기가 한 일은 자기에게 알리지 않는다. 받을 수 없는 계정(탈퇴·인증 대기·없음)은 조용히 건너뛴다
        if (Long.valueOf(recipientId).equals(command.actorId()) || !recipients.canNotify(recipientId)) {
            return;
        }
        Instant now = clock.instant();
        Notification notification = notificationRepository.save(Notification.of(recipientId, command.type(),
                command.actorId(), command.groupId(), command.spaceId(), command.handoverId(), command.invitationId(),
                command.target(), now));
        if (command.type().mailed() && recipients.canMail(recipientId)) {
            mailRepository.save(NotificationMail.pending(notification.getId(), now));
            wakeWorkerAfterCommit();
        }
    }

    private void wakeWorkerAfterCommit() {
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                trigger.wake();
            }
        });
    }
}
