package com.back.handover.application;

import static com.back.handover.domain.HandoverRepository.SIGNING;

import com.back.common.error.BusinessException;
import com.back.common.error.ErrorCode;
import com.back.group.domain.Group;
import com.back.group.domain.GroupRepository;
import com.back.handover.domain.Handover;
import com.back.handover.domain.HandoverRepository;
import com.back.handover.event.HandoverEvents;
import com.back.space.domain.SpaceRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.HashSet;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** 긴급 재지정과 운영자에 의한 인계 취소. 긴급 재지정은 그룹·스페이스 행을 잠근 뒤 같은 트랜잭션에서 부른다. */
@Component
@RequiredArgsConstructor
public class HandoverCancellationImpl implements HandoverCancellation {

    private final HandoverRepository handoverRepository;
    private final GroupRepository groupRepository;
    private final SpaceRepository spaceRepository;
    private final HandoverExpirer expirer;
    private final ApplicationEventPublisher eventPublisher;
    private final Clock clock;

    @Override
    @Transactional
    public void cancelForForcedReassignment(long spaceId, long actorId, long previousAssigneeId,
            @Nullable Long newAssigneeId) {
        Set<Long> silenced = new HashSet<>();
        silenced.add(previousAssigneeId);
        if (newAssigneeId != null) {
            silenced.add(newAssigneeId);
        }
        // 이미 만료된 인계는 "긴급 재지정"이 아니라 "기한 만료"로 남는다 (EXP-11).
        // 이 정리도 재지정한 사람의 행위 안에서 일어나므로 행위자에게 알리지 않는다
        Set<Long> silencedExpiry = new HashSet<>(silenced);
        silencedExpiry.add(actorId);
        expirer.expireOverdueOf(spaceId, silencedExpiry);
        Instant now = clock.instant();
        handoverRepository.findOngoingForUpdate(spaceId, now, SIGNING).ifPresent(handover -> {
            handover.cancelByForcedReassignment(actorId, now);
            long ownerId = groupRepository.findById(handover.getGroupId()).orElseThrow().getOwnerId();
            eventPublisher.publishEvent(HandoverEvents.Cancelled.of(handover, ownerId, actorId, silenced));
        });
        handoverRepository.flush();
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void cancelByOperator(long handoverId, long operatorId) {
        long spaceId = handoverRepository.findSpaceId(handoverId)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
        long groupId = spaceRepository.findGroupId(spaceId)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
        Group group = groupRepository.findForUpdate(groupId)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
        spaceRepository.findForUpdate(spaceId).orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
        Handover handover = handoverRepository.findForUpdate(handoverId)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
        handover.cancelByOperator(operatorId, clock.instant());
        eventPublisher.publishEvent(HandoverEvents.Cancelled.of(handover, group.getOwnerId(), operatorId, Set.of()));
        handoverRepository.flush();
    }
}
