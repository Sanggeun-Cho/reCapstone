package com.back.notification.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.jspecify.annotations.Nullable;

/**
 * 알림 한 건 (정책 11.2). 받는 사람마다 한 행이고, 문구는 저장하지 않고 읽을 때 지금 이름으로 만든다.
 * 90일이 지나거나 받는 사람이 탈퇴하면 실제로 지우므로 감사 필드와 {@code deleted_at}을 두지 않는다 (AGENTS.md 엔티티 예외).
 */
@Getter
@Entity
@Table(name = "notification")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Notification {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private Long recipientId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private NotificationType type;

    private Long actorId;

    private Long groupId;

    private Long spaceId;

    private Long handoverId;

    private Long invitationId;

    @Enumerated(EnumType.STRING)
    private NotificationTarget targetType;

    private Instant readAt;

    @Column(nullable = false)
    private Instant createdAt;

    /** 대상 id는 계층을 함께 가진다: 인계는 스페이스·그룹, 스페이스와 초대는 그룹 (V9 제약) */
    public static Notification of(long recipientId, NotificationType type, @Nullable Long actorId,
            @Nullable Long groupId, @Nullable Long spaceId, @Nullable Long handoverId, @Nullable Long invitationId,
            @Nullable NotificationTarget targetType, Instant now) {
        Notification notification = new Notification();
        notification.recipientId = recipientId;
        notification.type = type;
        notification.actorId = actorId;
        notification.groupId = groupId;
        notification.spaceId = spaceId;
        notification.handoverId = handoverId;
        notification.invitationId = invitationId;
        notification.targetType = targetType;
        notification.createdAt = now;
        return notification;
    }

    /** 읽음으로 표시한다. 이미 읽었으면 읽은 시각을 바꾸지 않는다 (멱등) */
    public void markRead(Instant now) {
        if (readAt == null) {
            readAt = now;
        }
    }
}
