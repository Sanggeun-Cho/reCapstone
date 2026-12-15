package com.back.notification.domain;

import io.swagger.v3.oas.annotations.media.Schema;

/** 알림에서 이동할 대상의 종류 */
@Schema(description = "GROUP: 그룹 화면, SPACE: 스페이스, HANDOVER: 인계 상세, INVITATION: 받은 초대 목록")
public enum NotificationTarget {
    GROUP, SPACE, HANDOVER, INVITATION
}
