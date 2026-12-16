package com.back.handover.domain;

import com.back.common.entity.BaseEntity;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Duration;
import java.time.Instant;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import com.back.common.error.BusinessException;
import com.back.common.error.ErrorCode;
import org.hibernate.annotations.ColumnTransformer;
import org.hibernate.annotations.SQLRestriction;

/**
 * 인계 한 건 (정책 제5장). 인계자 → 인수자 → 관리자 순서로 서명해 담당자를 넘긴다.
 * 상태 전이와 차례 판정은 이 엔티티 안에 둔다. 서명 기록은 단계별 열에 둔다.
 */
@Getter
@Entity
@Table(name = "handover")
@SQLRestriction(BaseEntity.NOT_DELETED)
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

    @Schema(description = "REJECTED: 거부, FORCED_REASSIGNMENT: 긴급 재지정, EXPIRED: 기한 만료, OPERATOR_CANCELLED: 운영자 취소 (정책 5.4, 5.5, 10.7 제4항)")
    public enum CancelReason {
        REJECTED, FORCED_REASSIGNMENT, EXPIRED,
        /** 운영자가 진행 중인 인계를 취소함 (정책 10.7 제4항). 사유 문장은 운영 기록에만 남긴다 */
        OPERATOR_CANCELLED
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

    /** 만료 임박 알림을 만든 시각. 인계마다 한 번만 알린다 (정책 11.1) */
    private Instant expiryRemindedAt;

    /** 인계를 시작한다. 기한은 시작 시각 + {@code expiry} (정책 5.5 제1항). */
    public static Handover start(long spaceId, long groupId, long assignorId, long receiverId, String snapshot,
            Instant now, Duration expiry) {
        Handover handover = new Handover();
        handover.spaceId = spaceId;
        handover.groupId = groupId;
        handover.assignorId = assignorId;
        handover.receiverId = receiverId;
        handover.ongoingReceiverId = receiverId;
        handover.status = Status.ASSIGNOR_TURN;
        handover.snapshot = snapshot;
        handover.startedAt = now;
        handover.expiresAt = now.plus(expiry);
        return handover;
    }

    /**
     * 자기 차례인 서명자가 서명한다. 관리자 차례에는 {@code ownerId}(지금의 OWNER)가 서명자다 (정책 5.3 제6항).
     * 관리자가 인계자나 인수자를 겸해도 한 번에 한 단계만 넘어간다 (정책 5.3 제3항).
     */
    public void sign(long userId, long ownerId, Instant now) {
        requireTurn(userId, ownerId, now);
        switch (status) {
            case ASSIGNOR_TURN -> {
                assignorSignedAt = now;
                status = Status.RECEIVER_TURN;
            }
            case RECEIVER_TURN -> {
                receiverSignedAt = now;
                status = Status.ADMIN_TURN;
            }
            case ADMIN_TURN -> {
                adminSignedAt = now;
                adminSignerId = userId;
                status = Status.COMPLETED;
                end(now);
            }
            default -> throw new IllegalStateException("서명 단계가 아님: " + status);
        }
    }

    /** 자기 차례인 서명자가 사유를 적고 거부한다. 인계는 취소된다 (정책 5.4). */
    public void reject(long userId, long ownerId, String reason, Instant now) {
        requireTurn(userId, ownerId, now);
        cancel(CancelReason.REJECTED, userId, now);
        rejectionReason = reason;
    }

    /** 긴급 재지정으로 취소한다 (정책 5.4 제2항). 끝난 인계에는 부를 수 없다. */
    public void cancelByForcedReassignment(long actorId, Instant now) {
        if (!isSigning()) {
            throw new IllegalStateException("이미 끝난 인계: " + id);
        }
        cancel(CancelReason.FORCED_REASSIGNMENT, actorId, now);
    }

    /**
     * 운영자가 취소한다 (정책 10.7 제4항). 끝났거나 기한이 지난 인계는 거부와 같은 순서(끝남 → 기한)로 409다.
     */
    public void cancelByOperator(long operatorId, Instant now) {
        requireOngoing(now);
        cancel(CancelReason.OPERATOR_CANCELLED, operatorId, now);
    }

    /** 기한이 지났으면 "기한 만료"로 취소한다. 종료 시각은 기한이다. 바꿨으면 true, 끝났거나 기한 전이면 변화 없이 false. */
    public boolean expire(Instant now) {
        if (!isSigning() || now.isBefore(expiresAt)) {
            return false;
        }
        cancel(CancelReason.EXPIRED, null, expiresAt);
        return true;
    }

    /**
     * 만료 임박을 표시한다. 진행 중이고, 기한까지 {@code lead} 이하로 남았고, 아직 알리지 않았을 때만 표시하고 true.
     * 기한 정각부터는 만료 정리가 맡는다.
     */
    public boolean markExpiryReminded(Instant now, Duration lead) {
        if (expiryRemindedAt != null || !isOngoing(now) || now.isBefore(expiresAt.minus(lead))) {
            return false;
        }
        expiryRemindedAt = now;
        return true;
    }

    /** 진행 중 = 서명 단계이고 {@code now < expiresAt} */
    public boolean isOngoing(Instant now) {
        return isSigning() && now.isBefore(expiresAt);
    }

    /** 보여 줄 상태. 기한이 지났지만 아직 정리되지 않은 인계는 취소로 본다 (정책 5.5 제3항). */
    public Status effectiveStatus(Instant now) {
        return isSigning() && !now.isBefore(expiresAt) ? Status.CANCELED : status;
    }

    /** 보여 줄 취소 사유. 정리 전의 만료도 {@code EXPIRED}다. */
    public CancelReason effectiveCancelReason(Instant now) {
        return isSigning() && !now.isBefore(expiresAt) ? CancelReason.EXPIRED : cancelReason;
    }

    /** 보여 줄 종료 시각. 정리 전의 만료는 기한이다. */
    public Instant effectiveEndedAt(Instant now) {
        return isSigning() && !now.isBefore(expiresAt) ? expiresAt : endedAt;
    }

    /** 지금 서명할 사람. 진행 중이 아니면 null. 관리자 차례면 {@code ownerId} */
    public Long currentSignerId(long ownerId, Instant now) {
        if (!isOngoing(now)) {
            return null;
        }
        return switch (status) {
            case ASSIGNOR_TURN -> assignorId;
            case RECEIVER_TURN -> receiverId;
            default -> ownerId;
        };
    }

    public boolean isCompleted() {
        return status == Status.COMPLETED;
    }

    private boolean isSigning() {
        return status == Status.ASSIGNOR_TURN || status == Status.RECEIVER_TURN || status == Status.ADMIN_TURN;
    }

    /**
     * 서명·거부할 수 있는지 끝남 → 기한 → 차례 순서로 확인한다. 서비스는 본인 재확인보다 먼저 부른다.
     * 차례가 아닌 사람의 요청이 재확인 실패 횟수에 잡히지 않게 하려는 것이다 (HO-19d).
     */
    public void requireTurn(long userId, long ownerId, Instant now) {
        requireOngoing(now);
        if (!Long.valueOf(userId).equals(currentSignerId(ownerId, now))) {
            throw new BusinessException(ErrorCode.HANDOVER_NOT_YOUR_TURN);
        }
    }

    /** 진행 중인지 끝남 → 기한 순서로 확인한다. 만료 정리까지 끝난 인계도 기한 만료로 답한다 */
    private void requireOngoing(Instant now) {
        if (status == Status.COMPLETED) {
            throw new BusinessException(ErrorCode.HANDOVER_ENDED, "이미 완료된 인계입니다.");
        }
        if (status == Status.CANCELED) {
            if (cancelReason == CancelReason.EXPIRED) {
                throw new BusinessException(ErrorCode.HANDOVER_EXPIRED);
            }
            throw new BusinessException(ErrorCode.HANDOVER_ENDED, "이미 취소된 인계입니다. 인계 기록에서 사유를 확인해 주세요.");
        }
        if (!now.isBefore(expiresAt)) {
            throw new BusinessException(ErrorCode.HANDOVER_EXPIRED);
        }
    }

    private void cancel(CancelReason reason, Long by, Instant at) {
        status = Status.CANCELED;
        cancelReason = reason;
        canceledBy = by;
        end(at);
    }

    private void end(Instant at) {
        endedAt = at;
        ongoingReceiverId = null;
    }
}
