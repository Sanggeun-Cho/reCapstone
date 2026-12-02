package com.back.space.api;

import com.back.common.error.ErrorCode;
import com.back.common.openapi.ApiErrors;
import com.back.common.openapi.ApiTags;
import com.back.common.security.AuthUser;
import com.back.space.application.SpaceDeletionService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * 스페이스 삭제 요청 (정책 3.4). OWNER와 담당자 중 한 사람이 요청하고 다른 사람이 승인한다.
 */
@Tag(name = ApiTags.SPACE_DELETION)
@RestController
@RequestMapping("/api/v1/spaces/{spaceId}/deletion-request")
@RequiredArgsConstructor
public class SpaceDeletionController {

    private final SpaceDeletionService deletionService;

    @Operation(summary = "스페이스 삭제 요청", description = "호출: OWNER, 담당자 · 본인 재확인 필요 · 담당자가 없거나 OWNER가 담당자를 겸하면 바로 삭제된다 · 정책 3.4, 7.5")
    @ApiErrors({ErrorCode.HANDOVER_IN_PROGRESS, ErrorCode.DELETION_REQUEST_EXISTS, ErrorCode.REAUTH_FAILED, ErrorCode.ACCOUNT_LOCKED})
    @PostMapping
    public SpaceDto.DeletionResultRes request(@AuthenticationPrincipal AuthUser user, @PathVariable long spaceId,
            @Valid @RequestBody SpaceDto.DeletionReq req) {
        return deletionService.request(user.userId(), spaceId, req);
    }

    @Operation(summary = "대기 중인 삭제 요청", description = "호출: OWNER, 담당자 · 정책 3.4")
    @GetMapping
    public SpaceDto.DeletionRequestRes pending(@AuthenticationPrincipal AuthUser user, @PathVariable long spaceId) {
        return deletionService.pending(user.userId(), spaceId);
    }

    @Operation(summary = "삭제 요청 승인", description = "호출: 요청하지 않은 쪽(OWNER 또는 담당자) · 본인 재확인 필요 · 승인하면 삭제된다 · 정책 3.4, 7.5")
    @ApiErrors({ErrorCode.DELETION_REQUEST_NOT_PENDING, ErrorCode.SELF_APPROVAL_NOT_ALLOWED, ErrorCode.REAUTH_FAILED, ErrorCode.ACCOUNT_LOCKED})
    @PostMapping("/approve")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void approve(@AuthenticationPrincipal AuthUser user, @PathVariable long spaceId,
            @Valid @RequestBody SpaceDto.DeletionReq req) {
        deletionService.approve(user.userId(), spaceId, req);
    }

    @Operation(summary = "삭제 요청 거절", description = "호출: 요청하지 않은 쪽(OWNER 또는 담당자) · 정책 3.4")
    @ApiErrors({ErrorCode.DELETION_REQUEST_NOT_PENDING, ErrorCode.SELF_APPROVAL_NOT_ALLOWED})
    @PostMapping("/reject")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void reject(@AuthenticationPrincipal AuthUser user, @PathVariable long spaceId,
            @Valid @RequestBody(required = false) SpaceDto.RejectReq req) {
        deletionService.reject(user.userId(), spaceId, req);
    }

    /** 요청한 사람의 철회. */
    @Operation(summary = "삭제 요청 철회", description = "호출: 요청한 사람 · 정책 3.4")
    @ApiErrors({ErrorCode.DELETION_REQUEST_NOT_PENDING})
    @DeleteMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void withdraw(@AuthenticationPrincipal AuthUser user, @PathVariable long spaceId) {
        deletionService.withdraw(user.userId(), spaceId);
    }
}
