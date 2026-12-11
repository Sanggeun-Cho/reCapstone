package com.back.notification.application;

/** 알림 읽음 표시 (정책 11.2 제2항). */
public interface NotificationService {

    /** 본인 알림 하나를 읽음으로 표시한다. 이미 읽었으면 그대로 둔다. 남의 것·없는 것은 {@code NOTIFICATION_NOT_FOUND} */
    void markRead(long userId, long notificationId);

    /** 본인의 안 읽은 알림을 모두 읽음으로 표시한다 */
    void markAllRead(long userId);
}
