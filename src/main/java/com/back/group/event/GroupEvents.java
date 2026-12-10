package com.back.group.event;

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

    public record InvitationAccepted(long invitationId, long groupId, long inviteeId, long ownerId) {
    }

    public record InvitationDeclined(long invitationId, long groupId, long inviteeId, long ownerId) {
    }

    /** OWNER가 멤버를 제거했다. 스스로 이탈은 알리지 않는다 */
    public record MemberRemoved(long groupId, long removedUserId, long actorId) {
    }

    public record OwnerTransferred(long groupId, long previousOwnerId, long newOwnerId) {
    }
}
