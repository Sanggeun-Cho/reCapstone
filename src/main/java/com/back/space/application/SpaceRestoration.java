package com.back.space.application;

import com.back.common.error.BusinessException;
import com.back.common.error.ErrorCode;
import com.back.group.GroupProperties;
import com.back.group.application.GroupRestoration;
import com.back.group.domain.Group;
import com.back.group.domain.GroupRepository;
import com.back.space.domain.Space;
import com.back.space.domain.SpaceRepository;
import com.back.space.event.SpaceEvents;
import java.time.Clock;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 운영자의 보관 스페이스 복구 (정책 10.6 제3항). 운영자 판정·재확인·운영 기록은 호출자가 같은 트랜잭션에서 한다.
 * 스페이스 자신이 삭제되어 있고 그룹이 활성일 때만 복구한다. 담당자는 그대로 돌아온다(보관 중 이탈·탈퇴로 비워졌으면 없음).
 */
@Component
@RequiredArgsConstructor
public class SpaceRestoration {

    private final SpaceRepository spaceRepository;
    private final GroupRepository groupRepository;
    private final GroupProperties properties;
    private final Clock clock;
    private final ApplicationEventPublisher eventPublisher;

    /**
     * 409 검사 순서: {@code GROUP_ARCHIVED} → {@code NOT_ARCHIVED} → {@code RESTORE_PERIOD_ENDED}.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void restore(long operatorId, long spaceId) {
        // 잠금 순서(그룹 → 스페이스)를 지키려고 그룹 id는 잠그지 않고 먼저 읽는다. 스페이스의 그룹은 바뀌지 않는다
        long groupId = spaceRepository.findAnyGroupId(spaceId)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
        Group group = groupRepository.findAnyForUpdate(groupId)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
        Space space = spaceRepository.findAnyForUpdate(spaceId)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
        if (group.isDeleted()) {
            throw new BusinessException(ErrorCode.GROUP_ARCHIVED);
        }
        if (!space.isDeleted()) {
            throw new BusinessException(ErrorCode.NOT_ARCHIVED);
        }
        if (!GroupRestoration.isWithinRetention(space.getDeletedAt(), clock.instant(), properties)) {
            throw new BusinessException(ErrorCode.RESTORE_PERIOD_ENDED);
        }
        space.restore();
        eventPublisher.publishEvent(new SpaceEvents.Restored(spaceId, groupId, group.getOwnerId(),
                space.getAssigneeId(), operatorId));
    }
}
