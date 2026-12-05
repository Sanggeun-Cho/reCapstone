package com.back.handover.application;

import java.util.Optional;
import org.springframework.stereotype.Component;

/**
 * 진행 중인 인계 상태 (정책 제5장). 진행 중 = 서명 단계이고 {@code now < expires_at}.
 */
@Component
public class HandoverStatusImpl implements HandoverStatus {

    // S5 구현 전: 진행 중인 인계는 없는 것으로 답한다

    @Override
    public Optional<Long> ongoingHandoverId(long spaceId) {
        return Optional.empty();
    }

    @Override
    public boolean anyInProgressInGroup(long groupId) {
        return false;
    }

    @Override
    public boolean isReceiver(long spaceId, long userId) {
        return false;
    }

    @Override
    public boolean isPartyInGroup(long groupId, long userId) {
        return false;
    }

    @Override
    public boolean isPartyAnywhere(long userId) {
        return false;
    }
}
