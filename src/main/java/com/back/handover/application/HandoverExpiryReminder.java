package com.back.handover.application;

import com.back.group.domain.Group;
import com.back.group.domain.GroupRepository;
import com.back.handover.domain.HandoverRepository;
import com.back.handover.event.HandoverEvents;
import com.back.notification.NotificationProperties;
import com.back.space.domain.SpaceRepository;
import java.time.Clock;
import java.time.Instant;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 인계 한 건의 만료 임박을 알린다 (정책 11.1). 다른 쓰기와 같은 순서(그룹 → 스페이스 → 인계 행)로 잠근 뒤 다시 확인한다.
 * 그룹 행을 잠그므로 OWNER 양도와 줄을 서고, 받는 사람은 그 순간 서명할 차례인 사람(관리자 차례면 그때의 OWNER) 한 명이다.
 */
@Component
@RequiredArgsConstructor
public class HandoverExpiryReminder {

    private final HandoverRepository handoverRepository;
    private final GroupRepository groupRepository;
    private final SpaceRepository spaceRepository;
    private final NotificationProperties properties;
    private final ApplicationEventPublisher eventPublisher;
    private final Clock clock;

    /** 알렸으면 true */
    @Transactional
    public boolean remind(long handoverId) {
        Long groupId = handoverRepository.findGroupId(handoverId).orElse(null);
        Group group = groupId == null ? null : groupRepository.findForUpdate(groupId).orElse(null);
        if (group == null) {
            return false;
        }
        Long spaceId = handoverRepository.findSpaceId(handoverId).orElse(null);
        if (spaceId == null || spaceRepository.findForUpdate(spaceId).isEmpty()) {
            return false;
        }
        Instant now = clock.instant();
        return handoverRepository.findForUpdate(handoverId)
                .filter(handover -> handover.markExpiryReminded(now, properties.expiryReminderLead()))
                .map(handover -> {
                    handoverRepository.flush();
                    eventPublisher.publishEvent(new HandoverEvents.ExpiryApproaching(handoverId, spaceId, groupId,
                            handover.currentSignerId(group.getOwnerId(), now)));
                    return true;
                })
                .orElse(false);
    }
}
