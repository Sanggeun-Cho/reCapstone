package com.back.handover.application;

import org.jspecify.annotations.Nullable;

/** 긴급 재지정이 진행 중인 인계를 취소한다 (정책 3.3, 5.4 제2항). 부르는 쪽의 트랜잭션 안에서 돈다. */
public interface HandoverCancellation {

    /**
     * 만료된 인계를 먼저 "기한 만료"로 정리하고, 아직 진행 중인 인계만 "긴급 재지정"으로 취소한다.
     * 두 취소 모두 이전·새 담당자에게는 알리지 않는다. 각자 해제·지정 알림을 받는다 (정책 11.1 제2항).
     *
     * @param newAssigneeId 새 담당자. 공석으로 재지정하면 null
     */
    void cancelForForcedReassignment(long spaceId, long actorId, long previousAssigneeId,
            @Nullable Long newAssigneeId);

    /**
     * 운영자의 인계 취소 (정책 10.7 제4항). 그룹 → 스페이스 → 인계 순서로 잠근다(6.7). 보관 중인 그룹·스페이스의 인계는 404다.
     * 끝난 인계는 409 {@code HANDOVER_ENDED}, 기한이 지난 인계는 409 {@code HANDOVER_EXPIRED}다.
     * 운영자 판정·재확인·운영 기록은 호출자가 같은 트랜잭션에서 한다.
     */
    void cancelByOperator(long handoverId, long operatorId);
}
