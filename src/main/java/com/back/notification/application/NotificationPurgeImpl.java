package com.back.notification.application;

import com.back.notification.NotificationProperties;
import com.back.notification.domain.NotificationRepository;
import java.time.Instant;
import java.util.Collection;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class NotificationPurgeImpl implements NotificationPurge {

    private final NotificationRepository notificationRepository;
    private final NotificationProperties properties;

    @Override
    public int deleteExpired(Instant now) {
        return notificationRepository.deleteCreatedAtOrBefore(now.minus(properties.retention()));
    }

    @Override
    public void deleteForGroups(Collection<Long> groupIds) {
        if (!groupIds.isEmpty()) {
            notificationRepository.deleteForGroups(groupIds);
        }
    }

    @Override
    public void deleteForSpaces(Collection<Long> spaceIds) {
        if (!spaceIds.isEmpty()) {
            notificationRepository.deleteForSpaces(spaceIds);
        }
    }
}
