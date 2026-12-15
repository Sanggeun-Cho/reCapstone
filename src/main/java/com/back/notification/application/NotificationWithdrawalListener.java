package com.back.notification.application;

import com.back.notification.domain.NotificationRepository;
import com.back.user.application.UserEvents;
import lombok.RequiredArgsConstructor;
import org.springframework.context.event.EventListener;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/**
 * 탈퇴하면 그 사람이 받은 알림과 메일 할 일(FK로 함께)을 바로 지운다 (정책 7.8, 11.2).
 * 그룹 이탈 처리(GroupWithdrawalListener)가 만든 취소 알림까지 지우도록 가장 나중에 돈다.
 * 그 사람이 행위자인 다른 사람의 알림은 남기고, 이름에 "(탈퇴)"를 붙여 보여 준다.
 */
@Component
@RequiredArgsConstructor
public class NotificationWithdrawalListener {

    private final NotificationRepository notificationRepository;

    @EventListener
    @Order(Ordered.LOWEST_PRECEDENCE)
    public void on(UserEvents.Withdrawn event) {
        notificationRepository.deleteByRecipient(event.userId());
    }
}
