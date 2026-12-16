package com.back.space.application;

import com.back.space.domain.SpaceRepository;
import com.back.space.event.SpaceEvents;
import com.back.user.application.UserEvents;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * 담당자가 정지되면 그 스페이스의 OWNER에게 알린다 (정책 10.7 제4항). 정지와 같은 트랜잭션에서 동기로 받는다.
 * 대상은 활성 그룹의 활성 스페이스이며 한 번의 SELECT로 OWNER까지 읽는다(스페이스 수와 관계없이 SQL 수가 같다, NFR-04).
 * 정지된 사람이 그 그룹의 OWNER이면 알리지 않는다(발행기는 행위자인 운영자만 뺀다).
 */
@Component
@RequiredArgsConstructor
public class SpaceSuspensionListener {

    private final SpaceRepository spaceRepository;
    private final ApplicationEventPublisher eventPublisher;

    @EventListener
    public void on(UserEvents.Suspended event) {
        for (SpaceRepository.AssignedSpace assigned : spaceRepository.findAssignedSpaces(event.userId())) {
            if (assigned.getOwnerId() == event.userId()) {
                continue;
            }
            eventPublisher.publishEvent(new SpaceEvents.AssigneeSuspended(assigned.getSpaceId(),
                    assigned.getGroupId(), assigned.getOwnerId(), event.operatorId()));
        }
    }
}
