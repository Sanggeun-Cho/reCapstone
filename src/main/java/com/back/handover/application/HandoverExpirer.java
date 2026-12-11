package com.back.handover.application;

import static com.back.handover.domain.HandoverRepository.SIGNING;

import com.back.group.domain.Group;
import com.back.group.domain.GroupRepository;
import com.back.handover.domain.Handover;
import com.back.handover.domain.HandoverRepository;
import com.back.handover.event.HandoverEvents;
import com.back.space.domain.SpaceRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 기한이 지났지만 아직 정리되지 않은 인계를 "기한 만료"로 정리한다 (정책 5.5 제3항). 종료 시각은 기한이다.
 * 정리할 행이 없으면 아무것도 하지 않는다(멱등). 잠금 순서는 그룹 → 스페이스 → 인계 행이다 (DESIGN_REVIEW.md 6.7).
 * <p>
 * 만료된 행을 건드리는 쓰기(다시 시작, 긴급 재지정, 그룹 이탈·멤버 제거, 탈퇴)는 먼저 이 컴포넌트로 그 행을 정리한다.
 * 정리하지 않으면 긴급 재지정이 만료된 인계를 "긴급 재지정으로 취소"로 잘못 남기고, 인수자의 멤버 행 삭제가
 * {@code ongoing_receiver_id} 복합 FK에 걸린다.
 * <p>
 * 실제로 정리한 건만 취소 알림을 낸다. 그룹이나 스페이스가 이미 삭제된(보관 중) 인계는 행만 정리하고 알리지 않는다 (6.17).
 */
@Component
@RequiredArgsConstructor
public class HandoverExpirer {

    private final HandoverRepository handoverRepository;
    private final GroupRepository groupRepository;
    private final SpaceRepository spaceRepository;
    private final ApplicationEventPublisher eventPublisher;
    private final Clock clock;

    /** 스페이스의 만료된 인계를 정리한다. 다시 시작이 그룹·스페이스 행을 잠근 뒤 부른다 */
    @Transactional
    public void expireOverdueOf(long spaceId) {
        expireOverdueOf(spaceId, Set.of());
    }

    /**
     * 스페이스의 만료된 인계를 정리한다. 긴급 재지정이 그룹·스페이스 행을 잠근 뒤 부른다.
     *
     * @param silenced 이 취소를 알리지 않을 사람 (긴급 재지정의 이전·새 담당자)
     */
    @Transactional
    public void expireOverdueOf(long spaceId, Set<Long> silenced) {
        Instant now = clock.instant();
        expireAll(handoverRepository.findOverdueForUpdate(spaceId, now, SIGNING), now, silenced);
    }

    /** 그룹에서 이 사용자가 인수자인 만료된 인계를 정리한다. 그룹 이탈·멤버 제거·탈퇴가 그룹 행을 잠근 뒤, 멤버 행을 지우기 전에 부른다 */
    @Transactional
    public void expireOverdueForReceiver(long groupId, long userId) {
        Instant now = clock.instant();
        expireAll(handoverRepository.findOverdueOfReceiverForUpdate(groupId, userId, now, SIGNING), now, Set.of());
    }

    /** 인계 한 건을 정리한다. 만료 작업이 건마다 자기 트랜잭션에서 부른다. 바꿨으면 true */
    @Transactional
    public boolean expire(long handoverId) {
        Long groupId = handoverRepository.findGroupId(handoverId).orElse(null);
        if (groupId == null) {
            return false;
        }
        // 다른 쓰기와 같은 순서로 잠근다. 삭제되어 보관 중인 그룹·스페이스는 그 행을 바꾸는 쓰기가 없으므로 잠그지 않아도 된다
        groupRepository.findForUpdate(groupId);
        handoverRepository.findSpaceId(handoverId).ifPresent(spaceRepository::findForUpdate);
        Instant now = clock.instant();
        return handoverRepository.findForUpdate(handoverId)
                .filter(handover -> handover.expire(now))
                .map(handover -> {
                    publishCancelled(handover, Set.of());
                    return true;
                })
                .orElse(false);
    }

    private void expireAll(List<Handover> overdue, Instant now, Set<Long> silenced) {
        List<Handover> expired = overdue.stream().filter(handover -> handover.expire(now)).toList();
        if (expired.isEmpty()) {
            return;
        }
        // 멤버 행 삭제(복합 FK)나 새 인계 저장(유니크 인덱스)보다 먼저 DB에 반영한다
        handoverRepository.flush();
        expired.forEach(handover -> publishCancelled(handover, silenced));
    }

    /** 살아 있는 그룹·스페이스의 인계만 알린다. 받는 사람은 인계자·인수자·지금의 OWNER */
    private void publishCancelled(Handover handover, Set<Long> silenced) {
        Group group = groupRepository.findById(handover.getGroupId()).orElse(null);
        if (group == null || spaceRepository.findById(handover.getSpaceId()).isEmpty()) {
            return;
        }
        eventPublisher.publishEvent(HandoverEvents.Cancelled.of(handover, group.getOwnerId(), null, silenced));
    }
}
