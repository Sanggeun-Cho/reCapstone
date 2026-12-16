package com.back.group.event;

import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * 그룹·초대·멤버의 일. 쓰기 트랜잭션 안에서 발행하고, 알림은 같은 트랜잭션에서 동기로 받는다 (DESIGN_REVIEW.md 6.17).
 * "OWNER"는 그 일이 일어난 순간(잠근 그룹 행)의 OWNER다.
 */
public final class GroupEvents {

    private GroupEvents() {
    }

    /** 초대. {@code inviteeId}는 초대받은 이메일로 가입한 사용자(없으면 null) */
    public record Invited(long invitationId, long groupId, @Nullable Long inviteeId, long actorId) {
    }

    /** OWNER가 대기 중인 초대를 취소했다. 다시 초대로 무효가 되거나 그룹 삭제로 함께 취소된 초대는 내지 않는다 */
    public record InvitationCancelled(long invitationId, long groupId, @Nullable Long inviteeId, long actorId) {
    }

    public record InvitationAccepted(long invitationId, long groupId, long inviteeId, long ownerId) {
    }

    public record InvitationDeclined(long invitationId, long groupId, long inviteeId, long ownerId) {
    }

    /** OWNER가 멤버를 제거했다 */
    public record MemberRemoved(long groupId, long removedUserId, long actorId) {
    }

    /** 멤버가 스스로 그룹을 나갔다(탈퇴로 떠나는 경우 포함). 보관 중인 그룹에서 떠나는 경우는 내지 않는다 */
    public record MemberLeft(long groupId, long leftUserId, long ownerId) {
    }

    /** OWNER가 그룹을 삭제했다(보관). {@code memberIds}는 삭제 순간의 멤버(OWNER 포함) */
    public record GroupDeleted(long groupId, long actorId, List<Long> memberIds) {

        public GroupDeleted {
            memberIds = List.copyOf(memberIds);
        }
    }

    public record OwnerTransferred(long groupId, long previousOwnerId, long newOwnerId) {
    }

    /** 운영자가 보관 중인 그룹을 복구했다 (정책 10.6 제2항). {@code memberIds}는 복구 순간의 멤버(OWNER 포함) */
    public record Restored(long groupId, long operatorId, List<Long> memberIds) {
    }
}
