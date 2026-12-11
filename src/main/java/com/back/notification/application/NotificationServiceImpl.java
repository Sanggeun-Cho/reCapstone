package com.back.notification.application;

import com.back.common.error.BusinessException;
import com.back.common.error.ErrorCode;
import com.back.notification.domain.NotificationRepository;
import java.time.Clock;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class NotificationServiceImpl implements NotificationService {

    private final NotificationRepository notificationRepository;
    private final Clock clock;

    @Override
    @Transactional
    public void markRead(long userId, long notificationId) {
        // 다른 사람의 알림은 403이 아니라 404다. 그 알림이 있다는 사실을 알리지 않는다 (정책 4.3 제5항)
        notificationRepository.findByIdAndRecipientId(notificationId, userId)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOTIFICATION_NOT_FOUND))
                .markRead(clock.instant());
    }

    @Override
    @Transactional
    public void markAllRead(long userId) {
        notificationRepository.markAllRead(userId, clock.instant());
    }
}
