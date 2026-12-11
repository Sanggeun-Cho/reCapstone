package com.back.operator.domain;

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
import org.hibernate.annotations.Immutable;

/**
 * 운영 기록 (정책 10.4). 추가 전용이며 DB 트리거가 UPDATE·DELETE를 거부한다.
 * <p>
 * 코드 규약과 달리 감사 필드와 {@code deleted_at}을 두지 않고 {@code BaseEntity}도 상속하지 않는다.
 * 누가 언제 남겼는지는 {@code operatorId}·{@code occurredAt}이 담는다. 대상은 FK 없이 종류와 번호로만 남기고,
 * 대상 이용자의 이름·이메일 같은 개인정보는 담지 않는다 (10.4 제4항·제5항).
 */
@Getter
@Entity
@Immutable
@Table(name = "operation_log")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class OperationLog {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private Long operatorId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private OperationAction action;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private OperationTargetType targetType;

    @Column(nullable = false)
    private Long targetId;

    @Column(nullable = false)
    private String reason;

    @Column(nullable = false)
    private Instant occurredAt;

    public OperationLog(long operatorId, OperationAction action, OperationTarget target, String reason,
            Instant occurredAt) {
        this.operatorId = operatorId;
        this.action = action;
        this.targetType = target.type();
        this.targetId = target.id();
        this.reason = reason;
        this.occurredAt = occurredAt;
    }
}
