package com.back.notification.application;

import com.back.common.api.PageDto;
import com.back.notification.api.NotificationDto;
import org.jspecify.annotations.Nullable;

/** 알림 목록과 안 읽은 수 (정책 11.2). 본인 것만 본다. */
public interface NotificationQueryService {

    int MAX_PAGE_SIZE = 100;

    /** id 내림차순 커서 목록. {@code cursor}는 앞 응답의 {@code nextCursor} */
    PageDto.CursorRes<NotificationDto.Res> list(long userId, @Nullable Long cursor, int size);

    NotificationDto.UnreadCountRes unreadCount(long userId);
}
