package com.back.operator.domain;

/**
 * 운영 기록의 대상 종류. 대상은 FK 없이 종류와 번호로만 남긴다 (정책 10.4 제4항).
 */
public enum OperationTargetType {
    USER,
    GROUP,
    SPACE,
    HANDOVER
}
