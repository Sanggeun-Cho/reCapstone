package com.back.notification.api;

import com.back.notification.domain.NotificationTarget;
import com.back.notification.domain.NotificationType;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import org.jspecify.annotations.Nullable;

public final class NotificationDto {

    private NotificationDto() {
    }

    /**
     * 알림 한 건 (정책 11.2).
     *
     * @param message 읽을 때의 이름으로 만든 문구. 볼 수 없게 된 대상이면 일반 문구
     * @param target 이동할 곳. 이동 대상이 없는 종류이거나 볼 수 없게 된 대상이면 null
     */
    public record Res(
            long id,
            NotificationType type,
            @Schema(example = "'회계 담당' 스페이스 인계에서 서명할 차례입니다. 2026-12-24 14:00까지 서명하거나 거부해 주세요.")
            String message,
            @Schema(nullable = true) @Nullable TargetRes target,
            boolean read,
            Instant createdAt) {
    }

    /** 이동할 곳. {@code INVITATION}의 id는 초대 id이고 화면은 받은 초대 목록으로 간다 */
    public record TargetRes(NotificationTarget type, long id) {
    }

    public record UnreadCountRes(long count) {
    }
}
