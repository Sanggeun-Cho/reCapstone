package com.back.handover.domain;

import com.back.common.entity.BaseEntity;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.persistence.Column;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import java.time.Duration;
import java.time.Instant;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.ColumnTransformer;

/**
 * 인계 한 건 (정책 제5장). 인계자 → 인수자 → 관리자 순서로 서명해 담당자를 넘긴다.
 * 상태 전이와 차례 판정은 이 엔티티 안에 둔다. 서명 기록은 단계별 열에 둔다.
 */
// Red 뼈대: 엔티티 매핑(@Entity, V6 테이블)은 구현 단계에서 붙인다
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Handover extends BaseEntity {

    /** 거부 사유 최대 길이 (정책 5.4 제1항) */
    public static final int REASON_MAX = 500;

    @Schema(description = "ASSIGNOR_TURN: 인계자 차례, RECEIVER_TURN: 인수자 차례, ADMIN_TURN: 관리자 차례, "
            + "COMPLETED: 완료, CANCELED: 취소 (정책 5.3, 5.4)")
    public enum Status {
        ASSIGNOR_TURN, RECEIVER_TURN, ADMIN_TURN, COMPLETED, CANCELED
    }

    @Schema(description = "서명 단계. ASSIGNOR: 인계자, RECEIVER: 인수자, ADMIN: 관리자 (정책 5.3)")
    public enum Step {
        ASSIGNOR, RECEIVER, ADMIN
    }

    @Schema(description = "REJECTED: 거부, FORCED_REASSIGNMENT: 긴급 재지정, EXPIRED: 기한 만료 (정책 5.4, 5.5)")
    public enum CancelReason {
        REJECTED, FORCED_REASSIGNMENT, EXPIRED
    }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private Long spaceId;

    @Column(nullable = false)
    private Long groupId;

    @Column(nullable = false)
    private Long assignorId;

    @Column(nullable = false)
    private Long receiverId;

    private Long ongoingReceiverId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Status status;

    @ColumnTransformer(write = "?::jsonb")
    @Column(nullable = false, columnDefinition = "jsonb")
    private String snapshot;

    @Column(nullable = false)
    private Instant startedAt;

    @Column(nullable = false)
    private Instant expiresAt;

    private Instant assignorSignedAt;

    private Instant receiverSignedAt;

    private Instant adminSignedAt;

    private Long adminSignerId;

    private Instant endedAt;

    @Enumerated(EnumType.STRING)
    private CancelReason cancelReason;

    private Long canceledBy;

    private String rejectionReason;

    /** 인계를 시작한다. 기한은 시작 시각 + {@code expiry} (정책 5.5 제1항). */
    public static Handover start(long spaceId, long groupId, long assignorId, long receiverId, String snapshot,
            Instant now, Duration expiry) {
        throw new UnsupportedOperationException("S5 구현 전");
    }

    /** 자기 차례인 서명자가 서명한다. 관리자 차례에는 {@code ownerId}가 서명자다. */
    public void sign(long userId, long ownerId, Instant now) {
        throw new UnsupportedOperationException("S5 구현 전");
    }

    /** 자기 차례인 서명자가 사유를 적고 거부한다. 인계는 취소된다 (정책 5.4). */
    public void reject(long userId, long ownerId, String reason, Instant now) {
        throw new UnsupportedOperationException("S5 구현 전");
    }

    /** 긴급 재지정으로 취소한다 (정책 5.4 제2항). 끝난 인계에는 부를 수 없다. */
    public void cancelByForcedReassignment(long actorId, Instant now) {
        throw new UnsupportedOperationException("S5 구현 전");
    }

    /** 기한이 지났으면 "기한 만료"로 취소한다. 종료 시각은 기한이다. 바꿨으면 true, 끝났거나 기한 전이면 변화 없이 false. */
    public boolean expire(Instant now) {
        throw new UnsupportedOperationException("S5 구현 전");
    }

    /** 진행 중 = 서명 단계이고 {@code now < expiresAt} */
    public boolean isOngoing(Instant now) {
        throw new UnsupportedOperationException("S5 구현 전");
    }
}
