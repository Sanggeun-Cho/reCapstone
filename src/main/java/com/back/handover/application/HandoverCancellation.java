package com.back.handover.application;

/** 긴급 재지정이 진행 중인 인계를 취소한다 (정책 3.3, 5.4 제2항). 부르는 쪽의 트랜잭션 안에서 돈다. */
public interface HandoverCancellation {

    /** 만료된 인계를 먼저 "기한 만료"로 정리하고, 아직 진행 중인 인계만 "긴급 재지정"으로 취소한다 */
    void cancelForForcedReassignment(long spaceId, long actorId);
}
