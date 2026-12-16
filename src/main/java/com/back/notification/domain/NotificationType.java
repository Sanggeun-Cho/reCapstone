package com.back.notification.domain;

import io.swagger.v3.oas.annotations.media.Schema;

/** 알림 종류 (정책 11.1). 끝의 네 개는 운영자 조치(S8-b2)다. */
@Schema(description = "알림 종류 (정책 11.1)")
public enum NotificationType {
    INVITED(false),
    INVITATION_ACCEPTED(false),
    INVITATION_DECLINED(false),
    INVITATION_CANCELLED(false),
    MEMBER_REMOVED(false),
    MEMBER_LEFT(false),
    GROUP_DELETED(false),
    ASSIGNED(false),
    UNASSIGNED(false),
    OWNER_TRANSFERRED(false),
    SPACE_DELETION_REQUESTED(false),
    SPACE_DELETION_APPROVED(false),
    SPACE_DELETION_REJECTED(false),
    SPACE_DELETION_EXPIRED(false),
    SPACE_DELETION_WITHDRAWN(false),
    HANDOVER_STARTED(false),
    SIGNATURE_TURN(true),
    HANDOVER_COMPLETED(false),
    HANDOVER_CANCELLED(false),
    HANDOVER_EXPIRING(true),
    // 운영자 조치 (정책 11.1, 10.7, 10.8). 메일 없음
    GROUP_RESTORED(false),
    SPACE_RESTORED(false),
    ASSIGNEE_CHANGED_BY_OPERATOR(false),
    ASSIGNEE_SUSPENDED(false);

    private final boolean mailed;

    NotificationType(boolean mailed) {
        this.mailed = mailed;
    }

    /** 메일로도 보내는 종류인지 (정책 11.3 제1항) */
    public boolean mailed() {
        return mailed;
    }
}
