package com.back.group.api;

import com.back.common.error.ErrorCode;
import com.back.common.openapi.ApiErrors;
import com.back.common.openapi.ApiTags;
import com.back.common.security.AuthUser;
import com.back.group.application.InvitationQueryService;
import com.back.group.application.InvitationService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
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
 * 그룹 초대 (정책 2.4). 보내기·취소·대기 목록은 OWNER가, 수락·거절은 초대받은 이메일의 사용자가 한다.
 */
@Tag(name = ApiTags.INVITATION)
@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class InvitationController {

    private final InvitationService invitationService;
    private final InvitationQueryService invitationQueryService;

    @Operation(summary = "초대하기", description = "호출: OWNER만 · 이메일로 초대한다. 같은 이메일을 다시 초대하면 이전 초대는 무효가 된다 · 정책 2.4")
    @ApiErrors({ErrorCode.ALREADY_GROUP_MEMBER})
    @PostMapping("/groups/{groupId}/invitations")
    @ResponseStatus(HttpStatus.CREATED)
    public InvitationDto.Res invite(@AuthenticationPrincipal AuthUser user, @PathVariable long groupId,
            @Valid @RequestBody InvitationDto.CreateReq req) {
        return invitationService.invite(user.userId(), groupId, req);
    }

    @Operation(summary = "그룹의 대기 중인 초대 목록", description = "호출: OWNER만 · 정책 2.4")
    @GetMapping("/groups/{groupId}/invitations")
    public List<InvitationDto.Res> pending(@AuthenticationPrincipal AuthUser user, @PathVariable long groupId) {
        return invitationQueryService.pendingOfGroup(user.userId(), groupId);
    }

    @Operation(summary = "초대 취소", description = "호출: OWNER만 · 수락되기 전의 초대만 취소한다 · 정책 2.4")
    @ApiErrors({ErrorCode.INVITATION_NOT_PENDING})
    @DeleteMapping("/groups/{groupId}/invitations/{invitationId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void cancel(@AuthenticationPrincipal AuthUser user, @PathVariable long groupId,
            @PathVariable long invitationId) {
        invitationService.cancel(user.userId(), groupId, invitationId);
    }

    @Operation(summary = "받은 초대 목록", description = "호출: 로그인한 이용자(본인 이메일로 온 초대) · 정책 2.4")
    @GetMapping("/users/me/invitations")
    public List<InvitationDto.ReceivedRes> received(@AuthenticationPrincipal AuthUser user) {
        return invitationQueryService.received(user.userId());
    }

    @Operation(summary = "초대 수락", description = "호출: 초대받은 이용자 · 수락하면 그룹 멤버가 된다 · 정책 2.4")
    @ApiErrors({ErrorCode.INVITATION_NOT_PENDING, ErrorCode.ALREADY_GROUP_MEMBER})
    @PostMapping("/invitations/{invitationId}/accept")
    public GroupDto.Res accept(@AuthenticationPrincipal AuthUser user, @PathVariable long invitationId) {
        return invitationService.accept(user.userId(), invitationId);
    }

    @Operation(summary = "초대 거절", description = "호출: 초대받은 이용자 · 정책 2.4")
    @ApiErrors({ErrorCode.INVITATION_NOT_PENDING})
    @PostMapping("/invitations/{invitationId}/decline")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void decline(@AuthenticationPrincipal AuthUser user, @PathVariable long invitationId) {
        invitationService.decline(user.userId(), invitationId);
    }
}
