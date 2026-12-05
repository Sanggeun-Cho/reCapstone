package com.back.handover.domain;

/** 고정 사유 (정책 9.5 제1항). FORCED_REASSIGNMENT는 화면에 "인계 없이 종료"로 보여 준다. */
public enum FrozenReason {
    HANDOVER_COMPLETED, FORCED_REASSIGNMENT
}
