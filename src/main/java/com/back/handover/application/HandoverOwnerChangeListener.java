package com.back.handover.application;

import com.back.group.event.GroupEvents;
import com.back.handover.domain.HandoverRepository;
import com.back.handover.event.HandoverEvents;
import java.time.Clock;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * OWNER가 바뀌면 관리자 차례인 진행 중 인계의 서명자도 새 OWNER로 바뀐다 (정책 5.3 제6항).
 * 새 OWNER가 모르고 기한을 넘기지 않게 그 인계마다 서명 차례를 알린다. 양도와 같은 트랜잭션에서 돈다.
 * 그룹 기능이 인계를 조회하지 않도록 인계 기능이 양도 이벤트를 받는다.
 */
@Component
@RequiredArgsConstructor
public class HandoverOwnerChangeListener {

    private final HandoverRepository handoverRepository;
    private final ApplicationEventPublisher eventPublisher;
    private final Clock clock;

    @EventListener
    public void on(GroupEvents.OwnerTransferred event) {
        handoverRepository.findOngoingAdminTurns(event.groupId(), clock.instant()).forEach(handover ->
                eventPublisher.publishEvent(new HandoverEvents.TurnArrived(handover.getId(), handover.getSpaceId(),
                        handover.getGroupId(), event.newOwnerId(), event.previousOwnerId())));
    }
}
