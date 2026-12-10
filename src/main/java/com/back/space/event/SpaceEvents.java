package com.back.space.event;

import org.jspecify.annotations.Nullable;

/**
 * 스페이스 담당자와 삭제 요청의 일. 쓰기 트랜잭션 안에서 발행하고, 알림은 같은 트랜잭션에서 동기로 받는다 (DESIGN_REVIEW.md 6.17).
 * "상대"는 삭제에 동의할 사람이다: 요청자가 OWNER면 담당자, 담당자면 OWNER (정책 3.4).
 */
public final class SpaceEvents {

    private SpaceEvents() {
    }

    /**
     * 담당자 지정(최초 지정·공석 충원)이나 긴급 재지정. 인계 완료로 바뀐 담당자는 인계 완료 알림이 맡으므로 이 이벤트를 내지 않는다.
     *
     * @param previousId 긴급 재지정으로 해제된 이전 담당자. 지정이면 null
     * @param newId 새 담당자. 공석으로 재지정하면 null
     */
    public record AssigneeChanged(long spaceId, long groupId, @Nullable Long previousId, @Nullable Long newId,
            long actorId) {
    }

    public record DeletionRequested(long spaceId, long groupId, long requesterId, long counterpartId) {
    }

    public record DeletionApproved(long spaceId, long groupId, long requesterId, long approverId) {
    }

    public record DeletionRejected(long spaceId, long groupId, long requesterId, long rejecterId) {
    }

    /** 요청한 사람이 대기 중인 요청을 철회했다 */
    public record DeletionWithdrawn(long spaceId, long groupId, long requesterId, @Nullable Long counterpartId) {
    }

    /** 7일 동안 승인되지 않아 만료되었다. 행위자가 없다. {@code counterpartId}는 담당자가 비었으면 null */
    public record DeletionExpired(long spaceId, long groupId, long requesterId, @Nullable Long counterpartId) {
    }
}
