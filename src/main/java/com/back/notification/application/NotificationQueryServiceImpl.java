package com.back.notification.application;

import static com.back.notification.application.NotificationMessages.person;

import com.back.common.api.PageDto;
import com.back.notification.api.NotificationDto;
import com.back.notification.domain.NotificationTarget;
import com.back.notification.domain.NotificationType;
import com.back.notification.query.NotificationQueryMapper;
import com.back.notification.query.NotificationQueryMapper.Row;
import java.time.Clock;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 목록은 문구 재료와 가림 여부를 한 번의 SELECT로 읽고 문구를 조립한다. 알림 수와 관계없이 SQL 수가 같다 (NFR-04).
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class NotificationQueryServiceImpl implements NotificationQueryService {

    private final NotificationQueryMapper mapper;
    private final NotificationMessages messages;
    private final Clock clock;

    @Override
    public PageDto.CursorRes<NotificationDto.Res> list(long userId, @Nullable Long cursor, int size) {
        var rows = mapper.findPage(userId, cursor, size + 1, clock.instant());
        return PageDto.CursorRes.of(rows.stream().map(this::toRes).toList(), size, NotificationDto.Res::id);
    }

    @Override
    public NotificationDto.UnreadCountRes unreadCount(long userId) {
        return new NotificationDto.UnreadCountRes(mapper.countUnread(userId));
    }

    private NotificationDto.Res toRes(Row row) {
        NotificationType type = NotificationType.valueOf(row.type());
        if (row.masked()) {
            return new NotificationDto.Res(row.id(), type, NotificationMessages.MASKED, null, row.read(),
                    row.createdAt());
        }
        var facts = new NotificationMessages.Facts(row.groupName(), row.spaceName(),
                person(row.actorName(), row.actorWithdrawn()), person(row.assignorName(), row.assignorWithdrawn()),
                person(row.receiverName(), row.receiverWithdrawn()), row.expiresAt(), row.cancelReason(),
                row.invitationEmail());
        return new NotificationDto.Res(row.id(), type, messages.message(type, facts), target(row), row.read(),
                row.createdAt());
    }

    private static NotificationDto.@Nullable TargetRes target(Row row) {
        if (row.targetType() == null) {
            return null;
        }
        NotificationTarget type = NotificationTarget.valueOf(row.targetType());
        Long id = switch (type) {
            case GROUP -> row.groupId();
            case SPACE -> row.spaceId();
            case HANDOVER -> row.handoverId();
            case INVITATION -> row.invitationId();
        };
        return id == null ? null : new NotificationDto.TargetRes(type, id);
    }
}
