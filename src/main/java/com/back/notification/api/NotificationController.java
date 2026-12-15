package com.back.notification.api;

import com.back.common.api.PageDto;
import com.back.common.error.ErrorCode;
import com.back.common.openapi.ApiErrors;
import com.back.common.openapi.ApiTags;
import com.back.common.security.AuthUser;
import com.back.notification.application.NotificationQueryService;
import com.back.notification.application.NotificationService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * 서비스 화면의 알림 (정책 11.2). 본인 알림만 본다. 화면은 주기적으로 조회한다(SSE·푸시 없음).
 */
@Tag(name = ApiTags.NOTIFICATION)
@RestController
@RequestMapping("/api/v1/notifications")
@RequiredArgsConstructor
public class NotificationController {

    private final NotificationQueryService queryService;
    private final NotificationService notificationService;

    @Operation(summary = "알림 목록",
            description = "호출: 로그인한 이용자 · 본인 알림만, 최신부터(id 내림차순) 커서 · 문구는 읽을 때의 이름으로 만들고, "
                    + "볼 수 없게 된 그룹·스페이스의 알림은 일반 문구와 target=null · 정책 11.2, 4.3 제5항")
    @GetMapping
    public PageDto.CursorRes<NotificationDto.Res> list(@AuthenticationPrincipal AuthUser user,
            @RequestParam(required = false) Long cursor,
            @RequestParam(defaultValue = "20") @Min(1) @Max(NotificationQueryService.MAX_PAGE_SIZE) int size) {
        return queryService.list(user.userId(), cursor, size);
    }

    @Operation(summary = "안 읽은 알림 수", description = "호출: 로그인한 이용자 · 정책 11.2")
    @GetMapping("/unread-count")
    public NotificationDto.UnreadCountRes unreadCount(@AuthenticationPrincipal AuthUser user) {
        return queryService.unreadCount(user.userId());
    }

    @Operation(summary = "알림 읽음",
            description = "호출: 받는 사람 본인 · 이미 읽었으면 읽은 시각을 바꾸지 않고 그대로 204 · 남의 알림은 404 · 정책 11.2 제2항")
    @ApiErrors(ErrorCode.NOTIFICATION_NOT_FOUND)
    @PostMapping("/{id}/read")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void read(@AuthenticationPrincipal AuthUser user, @PathVariable long id) {
        notificationService.markRead(user.userId(), id);
    }

    @Operation(summary = "모두 읽음", description = "호출: 로그인한 이용자 · 본인의 안 읽은 알림을 모두 읽음으로 · 정책 11.2 제2항")
    @PostMapping("/read-all")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void readAll(@AuthenticationPrincipal AuthUser user) {
        notificationService.markAllRead(user.userId());
    }
}
