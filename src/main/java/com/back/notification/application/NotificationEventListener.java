package com.back.notification.application;

import static com.back.notification.domain.NotificationTarget.GROUP;
import static com.back.notification.domain.NotificationTarget.HANDOVER;
import static com.back.notification.domain.NotificationTarget.INVITATION;
import static com.back.notification.domain.NotificationTarget.SPACE;

import com.back.group.event.GroupEvents;
import com.back.handover.event.HandoverEvents;
import com.back.notification.domain.NotificationTarget;
import com.back.notification.domain.NotificationType;
import com.back.space.event.SpaceEvents;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * 각 기능의 일을 받아 받는 사람과 이동 대상을 정하고 알림을 만든다 (이슈 #39 "이벤트별 받는 사람").
 * 업무와 같은 트랜잭션에서 동기로 받으므로 업무가 롤백되면 알림도 남지 않는다 (선례 GroupWithdrawalListener).
 * <p>
 * 이동 대상은 받는 사람마다 <b>역할로</b> 정한다(받는 사람 순서나 중복 제거 순서에 맡기지 않는다).
 * 행위자 제외와 받을 수 있는 계정 판정은 발행기가 한다.
 */
@Component
@RequiredArgsConstructor
public class NotificationEventListener {

    private final NotificationPublisher publisher;

    // --- 그룹·초대 ---

    @EventListener
    public void on(GroupEvents.Invited event) {
        if (event.inviteeId() != null) {
            Scope scope = Scope.invitation(event.groupId(), event.invitationId());
            publish(NotificationType.INVITED, event.actorId(), scope, Map.of(event.inviteeId(), INVITATION));
        }
    }

    @EventListener
    public void on(GroupEvents.InvitationCancelled event) {
        if (event.inviteeId() != null) {
            // 취소된 초대는 응답할 수 없고 그룹 멤버도 아니므로 이동 대상이 없다
            publish(NotificationType.INVITATION_CANCELLED, event.actorId(),
                    Scope.invitation(event.groupId(), event.invitationId()),
                    recipients().add(event.inviteeId(), null).map);
        }
    }

    @EventListener
    public void on(GroupEvents.InvitationAccepted event) {
        Scope scope = Scope.invitation(event.groupId(), event.invitationId());
        publish(NotificationType.INVITATION_ACCEPTED, event.inviteeId(), scope, Map.of(event.ownerId(), GROUP));
    }

    @EventListener
    public void on(GroupEvents.InvitationDeclined event) {
        Scope scope = Scope.invitation(event.groupId(), event.invitationId());
        publish(NotificationType.INVITATION_DECLINED, event.inviteeId(), scope, Map.of(event.ownerId(), GROUP));
    }

    @EventListener
    public void on(GroupEvents.MemberRemoved event) {
        // 제거된 사람은 멤버가 아니므로 이동 대상이 없다
        publish(NotificationType.MEMBER_REMOVED, event.actorId(), Scope.group(event.groupId()),
                recipients().add(event.removedUserId(), null).map);
    }

    @EventListener
    public void on(GroupEvents.MemberLeft event) {
        publish(NotificationType.MEMBER_LEFT, event.leftUserId(), Scope.group(event.groupId()),
                Map.of(event.ownerId(), GROUP));
    }

    @EventListener
    public void on(GroupEvents.GroupDeleted event) {
        // 삭제된 그룹으로는 이동할 수 없다. group_id는 영구 삭제 때 함께 지우려고 둔다
        Recipients to = recipients();
        event.memberIds().forEach(memberId -> to.add(memberId, null));
        publish(NotificationType.GROUP_DELETED, event.actorId(), Scope.group(event.groupId()), to.map);
    }

    @EventListener
    public void on(GroupEvents.OwnerTransferred event) {
        publish(NotificationType.OWNER_TRANSFERRED, event.previousOwnerId(), Scope.group(event.groupId()),
                Map.of(event.newOwnerId(), GROUP));
    }

    // --- 스페이스 ---

    @EventListener
    public void on(SpaceEvents.AssigneeChanged event) {
        Scope scope = Scope.space(event.groupId(), event.spaceId());
        if (event.previousId() != null) {
            // 긴급 재지정으로 해제된 사람은 스페이스에 접근할 수 없다 (정책 3.3 제4항)
            publish(NotificationType.UNASSIGNED, event.actorId(), scope, recipients().add(event.previousId(), null).map);
        }
        if (event.newId() != null) {
            publish(NotificationType.ASSIGNED, event.actorId(), scope, Map.of(event.newId(), SPACE));
        }
    }

    @EventListener
    public void on(SpaceEvents.DeletionRequested event) {
        publish(NotificationType.SPACE_DELETION_REQUESTED, event.requesterId(),
                Scope.space(event.groupId(), event.spaceId()), Map.of(event.counterpartId(), SPACE));
    }

    @EventListener
    public void on(SpaceEvents.DeletionApproved event) {
        // 스페이스가 삭제되었으므로 이동 대상이 없다. space_id는 영구 삭제 때 함께 지우려고 둔다
        publish(NotificationType.SPACE_DELETION_APPROVED, event.approverId(),
                Scope.space(event.groupId(), event.spaceId()), recipients().add(event.requesterId(), null).map);
    }

    @EventListener
    public void on(SpaceEvents.DeletionRejected event) {
        publish(NotificationType.SPACE_DELETION_REJECTED, event.rejecterId(),
                Scope.space(event.groupId(), event.spaceId()), Map.of(event.requesterId(), SPACE));
    }

    @EventListener
    public void on(SpaceEvents.DeletionWithdrawn event) {
        if (event.counterpartId() != null) {
            publish(NotificationType.SPACE_DELETION_WITHDRAWN, event.requesterId(),
                    Scope.space(event.groupId(), event.spaceId()), Map.of(event.counterpartId(), SPACE));
        }
    }

    @EventListener
    public void on(SpaceEvents.DeletionExpired event) {
        Recipients to = recipients().add(event.requesterId(), SPACE);
        if (event.counterpartId() != null) {
            to.add(event.counterpartId(), SPACE);
        }
        publish(NotificationType.SPACE_DELETION_EXPIRED, null, Scope.space(event.groupId(), event.spaceId()), to.map);
    }

    // --- 운영자 조치 (정책 11.1, 10.6, 10.7) ---

    @EventListener
    public void on(GroupEvents.Restored event) {
        Recipients to = recipients();
        event.memberIds().forEach(memberId -> to.add(memberId, GROUP));
        publish(NotificationType.GROUP_RESTORED, event.operatorId(), Scope.group(event.groupId()), to.map);
    }

    @EventListener
    public void on(SpaceEvents.Restored event) {
        Recipients to = recipients().add(event.ownerId(), SPACE);
        if (event.assigneeId() != null) {
            to.add(event.assigneeId(), SPACE);
        }
        publish(NotificationType.SPACE_RESTORED, event.operatorId(), Scope.space(event.groupId(), event.spaceId()),
                to.map);
    }

    @EventListener
    public void on(SpaceEvents.AssigneeChangedByOperator event) {
        // OWNER가 이전·새 담당자이면 해제·지정 알림만 받는다(한 사람에 한 번, 정책 11.1 제2항)
        if (Objects.equals(event.ownerId(), event.previousId()) || Objects.equals(event.ownerId(), event.newId())) {
            return;
        }
        publish(NotificationType.ASSIGNEE_CHANGED_BY_OPERATOR, event.operatorId(),
                Scope.space(event.groupId(), event.spaceId()), Map.of(event.ownerId(), SPACE));
    }

    @EventListener
    public void on(SpaceEvents.AssigneeSuspended event) {
        publish(NotificationType.ASSIGNEE_SUSPENDED, event.operatorId(), Scope.space(event.groupId(), event.spaceId()),
                Map.of(event.ownerId(), SPACE));
    }

    // --- 인계 ---

    @EventListener
    public void on(HandoverEvents.Started event) {
        publish(NotificationType.HANDOVER_STARTED, event.assignorId(),
                Scope.handover(event.groupId(), event.spaceId(), event.handoverId()),
                recipients().add(event.receiverId(), HANDOVER).add(event.ownerId(), HANDOVER).map);
    }

    @EventListener
    public void on(HandoverEvents.TurnArrived event) {
        publish(NotificationType.SIGNATURE_TURN, event.actorId(),
                Scope.handover(event.groupId(), event.spaceId(), event.handoverId()),
                Map.of(event.signerId(), HANDOVER));
    }

    @EventListener
    public void on(HandoverEvents.Completed event) {
        // 인계자는 완료와 함께 접근 권한을 잃는다 (정책 5.6 제2항)
        publish(NotificationType.HANDOVER_COMPLETED, event.actorId(),
                Scope.handover(event.groupId(), event.spaceId(), event.handoverId()),
                recipients().add(event.assignorId(), null).add(event.receiverId(), HANDOVER).map);
    }

    @EventListener
    public void on(HandoverEvents.Cancelled event) {
        Recipients to = recipients();
        for (long userId : new long[] {event.assignorId(), event.receiverId(), event.ownerId()}) {
            if (event.silenced().contains(userId)) {
                continue;
            }
            // 인계자나 OWNER는 인계 기록을 볼 수 있다. 인수자이기만 하면 볼 수 없다 (정책 5.4 제4항)
            boolean canView = userId == event.assignorId() || userId == event.ownerId();
            to.add(userId, canView ? HANDOVER : null);
        }
        publish(NotificationType.HANDOVER_CANCELLED, event.actorId(),
                Scope.handover(event.groupId(), event.spaceId(), event.handoverId()), to.map);
    }

    @EventListener
    public void on(HandoverEvents.ExpiryApproaching event) {
        publish(NotificationType.HANDOVER_EXPIRING, null,
                Scope.handover(event.groupId(), event.spaceId(), event.handoverId()),
                Map.of(event.signerId(), HANDOVER));
    }

    // --- 공통 ---

    private void publish(NotificationType type, @Nullable Long actorId, Scope scope,
            Map<Long, @Nullable NotificationTarget> recipients) {
        recipients.forEach((recipientId, target) -> publisher.publish(new NotificationCommand(recipientId, type,
                actorId, scope.groupId(), scope.spaceId(), scope.handoverId(), scope.invitationId(), target)));
    }

    private static Recipients recipients() {
        return new Recipients();
    }

    /** 받는 사람 → 이동 대상(없으면 null). 같은 사람은 처음 넣은 한 번만 받는다 */
    private static final class Recipients {

        private final Map<Long, @Nullable NotificationTarget> map = new LinkedHashMap<>();

        Recipients add(long userId, @Nullable NotificationTarget target) {
            map.putIfAbsent(userId, target);
            return this;
        }
    }

    /** 알림이 가리키는 대상 id. 계층(인계 → 스페이스 → 그룹)을 함께 둔다 (V9 제약) */
    private record Scope(Long groupId, @Nullable Long spaceId, @Nullable Long handoverId,
            @Nullable Long invitationId) {

        static Scope group(long groupId) {
            return new Scope(groupId, null, null, null);
        }

        static Scope invitation(long groupId, long invitationId) {
            return new Scope(groupId, null, null, invitationId);
        }

        static Scope space(long groupId, long spaceId) {
            return new Scope(groupId, spaceId, null, null);
        }

        static Scope handover(long groupId, long spaceId, long handoverId) {
            return new Scope(groupId, spaceId, handoverId, null);
        }
    }
}
