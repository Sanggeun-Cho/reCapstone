package com.back.operator.domain;

/**
 * 운영 기록의 대상.
 */
public record OperationTarget(OperationTargetType type, long id) {

    public static OperationTarget user(long userId) {
        return new OperationTarget(OperationTargetType.USER, userId);
    }

    public static OperationTarget group(long groupId) {
        return new OperationTarget(OperationTargetType.GROUP, groupId);
    }

    public static OperationTarget space(long spaceId) {
        return new OperationTarget(OperationTargetType.SPACE, spaceId);
    }

    public static OperationTarget handover(long handoverId) {
        return new OperationTarget(OperationTargetType.HANDOVER, handoverId);
    }
}
