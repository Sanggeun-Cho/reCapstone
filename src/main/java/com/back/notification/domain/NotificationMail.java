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

/**
 * 알림 메일 할 일 (아웃박스, 정책 11.3). 알림과 같은 트랜잭션에서 만들고, 커밋 뒤 처리기가 보낸 다음 지운다.
 * 처리기는 이 행을 네이티브 SQL로 가져가고 바꾼다({@code FOR UPDATE SKIP LOCKED}). 감사 필드와 {@code deleted_at}은 두지 않는다.
 */
@Getter
@Entity
@Table(name = "notification_mail")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class NotificationMail {

    public enum Status {
        PENDING, RUNNING, FAILED
    }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private Long notificationId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Status status;

    @Column(nullable = false)
    private int attempts;

    @Column(nullable = false)
    private Instant nextAttemptAt;

    private String lastErrorCode;

    @Column(nullable = false)
    private Instant createdAt;

    @Column(nullable = false)
    private Instant updatedAt;

    /** 바로 보낼 수 있는 할 일 */
    public static NotificationMail pending(long notificationId, Instant now) {
        NotificationMail mail = new NotificationMail();
        mail.notificationId = notificationId;
        mail.status = Status.PENDING;
        mail.nextAttemptAt = now;
        mail.createdAt = now;
        mail.updatedAt = now;
        return mail;
    }
}
