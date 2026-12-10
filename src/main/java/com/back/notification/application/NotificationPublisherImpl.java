package com.back.notification.application;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** 업무 변경과 알림이 함께 커밋되거나 함께 롤백되도록 부르는 쪽의 트랜잭션을 요구한다. */
@Service
@Transactional(propagation = Propagation.MANDATORY)
public class NotificationPublisherImpl implements NotificationPublisher {

    @Override
    public void publish(NotificationCommand command) {
        throw new UnsupportedOperationException("S7-b 구현 전");
    }
}
