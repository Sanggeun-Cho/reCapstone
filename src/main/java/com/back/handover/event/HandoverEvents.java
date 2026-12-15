package com.back.handover.event;

import com.back.handover.domain.Handover;
import java.util.Set;
import org.jspecify.annotations.Nullable;

/**
 * 인계의 일. 쓰기 트랜잭션 안에서 발행하고, 알림은 같은 트랜잭션에서 동기로 받는다 (DESIGN_REVIEW.md 6.17).
 * "OWNER"는 그 일이 일어난 순간의 그룹 OWNER다.
 */
public final class HandoverEvents {

    private HandoverEvents() {
    }

    public record Started(long handoverId, long spaceId, long groupId, long assignorId, long receiverId,
            long ownerId) {
    }

    /** 서명 차례가 {@code signerId}에게 왔다. 앞 서명, 또는 관리자 차례 중 OWNER 양도 */
    public record TurnArrived(long handoverId, long spaceId, long groupId, long signerId, @Nullable Long actorId) {
    }

    /** 관리자 서명으로 완료되었다. {@code actorId}는 관리자 서명자 */
    public record Completed(long handoverId, long spaceId, long groupId, long assignorId, long receiverId,
            long actorId) {
    }

    /**
     * 거부·긴급 재지정·기한 만료로 취소되었다. 기한 만료는 행위자가 없다.
     *
     * @param silenced 이 취소를 알리지 않을 사람. 긴급 재지정이면 이전·새 담당자다(각자 해제·지정 알림을 받는다, 정책 11.1 제2항)
     */
    public record Cancelled(long handoverId, long spaceId, long groupId, Handover.CancelReason reason,
            long assignorId, long receiverId, long ownerId, @Nullable Long actorId, Set<Long> silenced) {

        public static Cancelled of(Handover handover, long ownerId, @Nullable Long actorId, Set<Long> silenced) {
            return new Cancelled(handover.getId(), handover.getSpaceId(), handover.getGroupId(),
                    handover.getCancelReason(), handover.getAssignorId(), handover.getReceiverId(), ownerId, actorId,
                    Set.copyOf(silenced));
        }
    }

    /** 기한이 다가온다(인계마다 한 번). {@code signerId}는 그 순간 서명할 차례인 사람 */
    public record ExpiryApproaching(long handoverId, long spaceId, long groupId, long signerId) {
    }
}
