package com.back.handover.application;

import static com.back.handover.domain.HandoverRepository.SIGNING;

import com.back.handover.domain.HandoverRepository;
import java.time.Clock;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 진행 중인 인계 상태 (정책 제5장). 모든 판정이 "진행 중 = 서명 단계 + {@code now < expires_at}"을 쓴다.
 * 그래서 잠금, 인수자 권한, 그룹 삭제·이탈·탈퇴 차단이 정리 작업을 기다리지 않고 기한에 정확히 풀린다 (DESIGN_REVIEW.md 6.12).
 */
@Component
@RequiredArgsConstructor
public class HandoverStatusImpl implements HandoverStatus {

    private final HandoverRepository handoverRepository;
    private final Clock clock;

    @Override
    public Optional<Long> ongoingHandoverId(long spaceId) {
        return handoverRepository.findOngoingId(spaceId, clock.instant(), SIGNING);
    }

    @Override
    public boolean anyInProgressInGroup(long groupId) {
        return handoverRepository.existsOngoingInGroup(groupId, clock.instant(), SIGNING);
    }

    @Override
    public boolean isReceiver(long spaceId, long userId) {
        return handoverRepository.existsOngoingReceiver(spaceId, userId, clock.instant(), SIGNING);
    }

    @Override
    public boolean isPartyInGroup(long groupId, long userId) {
        return handoverRepository.existsOngoingPartyInGroup(groupId, userId, clock.instant(), SIGNING);
    }

    @Override
    public boolean isPartyAnywhere(long userId) {
        return handoverRepository.existsOngoingPartyAnywhere(userId, clock.instant());
    }
}
