package com.back.handover.application;

import static com.back.handover.domain.HandoverRepository.SIGNING;

import com.back.handover.domain.HandoverRepository;
import java.time.Clock;
import java.time.Instant;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** 긴급 재지정에 의한 인계 취소. 긴급 재지정이 그룹·스페이스 행을 잠근 뒤 같은 트랜잭션에서 부른다. */
@Component
@RequiredArgsConstructor
public class HandoverCancellationImpl implements HandoverCancellation {

    private final HandoverRepository handoverRepository;
    private final HandoverExpirer expirer;
    private final Clock clock;

    @Override
    @Transactional
    public void cancelForForcedReassignment(long spaceId, long actorId) {
        // 이미 만료된 인계는 "긴급 재지정"이 아니라 "기한 만료"로 남는다 (EXP-11)
        expirer.expireOverdueOf(spaceId);
        Instant now = clock.instant();
        handoverRepository.findOngoingForUpdate(spaceId, now, SIGNING)
                .ifPresent(handover -> handover.cancelByForcedReassignment(actorId, now));
        handoverRepository.flush();
    }
}
