package com.back.space.application;

import com.back.group.domain.Group;
import com.back.group.domain.GroupRepository;
import com.back.space.domain.Space;
import com.back.space.domain.SpaceDeletionRequestRepository;
import com.back.space.domain.SpaceRepository;
import com.back.space.event.SpaceEvents;
import java.time.Clock;
import java.time.Instant;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 기한이 지난 대기 삭제 요청 한 건을 만료로 바꾸고 요청자와 상대에게 알린다 (정책 3.4 제4항, 11.1).
 * 다른 쓰기와 같은 순서(그룹 → 스페이스 → 요청 행)로 잠근다. 그룹·스페이스가 삭제되었으면 요청은 이미 무효이므로 건너뛴다.
 */
@Component
@RequiredArgsConstructor
public class SpaceDeletionExpirer {

    private final SpaceDeletionRequestRepository requestRepository;
    private final SpaceRepository spaceRepository;
    private final GroupRepository groupRepository;
    private final ApplicationEventPublisher eventPublisher;
    private final Clock clock;

    /** 만료시켰으면 true */
    @Transactional
    public boolean expire(long requestId) {
        Long spaceId = requestRepository.findSpaceId(requestId).orElse(null);
        Long groupId = spaceId == null ? null : spaceRepository.findGroupId(spaceId).orElse(null);
        if (groupId == null) {
            return false;
        }
        Group group = groupRepository.findForUpdate(groupId).orElse(null);
        Space space = group == null ? null : spaceRepository.findForUpdate(spaceId).orElse(null);
        if (space == null) {
            return false;
        }
        Instant now = clock.instant();
        return requestRepository.findForUpdate(requestId)
                .filter(request -> request.expire(now))
                .map(request -> {
                    requestRepository.flush();
                    eventPublisher.publishEvent(new SpaceEvents.DeletionExpired(spaceId, groupId,
                            request.getRequesterId(),
                            SpaceDeletionServiceImpl.counterpart(request.getRequesterId(),
                                    new SpaceAccessPolicy.Target(space, group, false))));
                    return true;
                })
                .orElse(false);
    }
}
