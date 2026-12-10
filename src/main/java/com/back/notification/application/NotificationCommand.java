package com.back.notification.application;

import com.back.notification.domain.NotificationTarget;
import com.back.notification.domain.NotificationType;
import org.jspecify.annotations.Nullable;

/**
 * 알림 한 건을 만드는 명령. 받는 사람마다 하나다.
 *
 * @param target 받는 사람이 그 순간 이동할 수 있는 대상. 없으면 null
 */
public record NotificationCommand(long recipientId, NotificationType type, @Nullable Long actorId,
        @Nullable Long groupId, @Nullable Long spaceId, @Nullable Long handoverId, @Nullable Long invitationId,
        @Nullable NotificationTarget target) {
}
