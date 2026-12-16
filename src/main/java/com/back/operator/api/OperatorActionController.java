package com.back.operator.api;

import com.back.common.error.ErrorCode;
import com.back.common.openapi.ApiErrors;
import com.back.common.openapi.ApiTags;
import com.back.common.security.AuthUser;
import com.back.operator.application.OperatorActionService;
import com.back.space.api.SpaceDto;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * 운영자의 변경 작업과 회원 정지 (정책 10.6, 10.7). 모두 운영자(2단계 인증 확인 세션)와 본인 재확인이 필요하고 운영 기록을 남긴다.
 */
@Tag(name = ApiTags.OPERATOR)
@RestController
@RequestMapping("/api/v1/operator")
@RequiredArgsConstructor
public class OperatorActionController {

    private static final String COMMON = "호출: 운영자(2단계 인증 확인을 마친 세션) · 본인 재확인과 사유 필요 · 운영 기록을 남긴다 · ";

    private final OperatorActionService actionService;

    @Operation(summary = "보관 중인 그룹 복구", description = COMMON
            + "보관 기간(30일) 안의 그룹을 되살린다. 함께 숨었던 스페이스는 돌아오고, 따로 삭제한 스페이스와 무효가 된 초대·삭제 요청은 "
            + "돌아오지 않는다 · 보관 중에 OWNER가 탈퇴한 그룹은 복구하지 않는다 · 멤버에게 알린다 · 정책 10.6 제2항")
    @ApiErrors({ErrorCode.OPERATOR_TWO_FACTOR_REQUIRED, ErrorCode.REAUTH_FAILED, ErrorCode.ACCOUNT_LOCKED,
            ErrorCode.NOT_ARCHIVED, ErrorCode.RESTORE_PERIOD_ENDED, ErrorCode.RESTORE_OWNER_WITHDRAWN})
    @PostMapping("/groups/{groupId}/restore")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void restoreGroup(@AuthenticationPrincipal AuthUser user, @PathVariable long groupId,
            @Valid @RequestBody OperatorDto.ActionReq req) {
        actionService.restoreGroup(user.userId(), groupId, req);
    }

    @Operation(summary = "보관 중인 스페이스 복구", description = COMMON
            + "따로 삭제한 스페이스를 보관 기간(30일) 안에 되살린다. 그룹이 보관 중이면 그룹을 먼저 복구한다 · "
            + "OWNER와 담당자에게 알린다 · 정책 10.6 제3항")
    @ApiErrors({ErrorCode.OPERATOR_TWO_FACTOR_REQUIRED, ErrorCode.REAUTH_FAILED, ErrorCode.ACCOUNT_LOCKED,
            ErrorCode.NOT_ARCHIVED, ErrorCode.RESTORE_PERIOD_ENDED, ErrorCode.GROUP_ARCHIVED})
    @PostMapping("/spaces/{spaceId}/restore")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void restoreSpace(@AuthenticationPrincipal AuthUser user, @PathVariable long spaceId,
            @Valid @RequestBody OperatorDto.ActionReq req) {
        actionService.restoreSpace(user.userId(), spaceId, req);
    }

    @Operation(summary = "진행 중인 인계 취소", description = COMMON
            + "인계 기록에는 \"운영자 취소\"로 남고 운영자 이름·사유는 보이지 않는다 · 인계자·인수자·OWNER에게 알린다 · "
            + "끝났거나 기한이 지난 인계는 취소할 수 없다 · 정책 10.6 제4항")
    @ApiErrors({ErrorCode.OPERATOR_TWO_FACTOR_REQUIRED, ErrorCode.REAUTH_FAILED, ErrorCode.ACCOUNT_LOCKED,
            ErrorCode.HANDOVER_ENDED, ErrorCode.HANDOVER_EXPIRED})
    @PostMapping("/handovers/{handoverId}/cancellation")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void cancelHandover(@AuthenticationPrincipal AuthUser user, @PathVariable long handoverId,
            @Valid @RequestBody OperatorDto.ActionReq req) {
        actionService.cancelHandover(user.userId(), handoverId, req);
    }

    @Operation(summary = "스페이스 담당자 지정·비우기", description = COMMON
            + "userId가 null이면 비운다 · 담당자가 있으면 긴급 재지정과 같은 효과(진행 중인 인계 취소, 인수인계서 고정, 대화 기록 리셋), "
            + "없으면 최초 지정·공석 충원 · 변경 이력에는 \"운영자\"와 사유 \"운영자 조치\"로 남는다 · 정책 10.6 제5항")
    @ApiErrors({ErrorCode.OPERATOR_TWO_FACTOR_REQUIRED, ErrorCode.REAUTH_FAILED, ErrorCode.ACCOUNT_LOCKED,
            ErrorCode.NOT_GROUP_MEMBER})
    @PutMapping("/spaces/{spaceId}/assignee")
    public SpaceDto.Res changeAssignee(@AuthenticationPrincipal AuthUser user, @PathVariable long spaceId,
            @Valid @RequestBody OperatorDto.AssigneeReq req) {
        return actionService.changeAssignee(user.userId(), spaceId, req);
    }

    @Operation(summary = "2단계 인증 초기화", description = COMMON
            + "이용자와 다른 운영자가 대상이며 자기 계정은 안 된다 · 그 계정의 모든 세션을 종료하고 보안 안내 메일을 보낸다 · "
            + "정책 10.6 제6항·제7항")
    @ApiErrors({ErrorCode.OPERATOR_TWO_FACTOR_REQUIRED, ErrorCode.REAUTH_FAILED, ErrorCode.ACCOUNT_LOCKED,
            ErrorCode.OPERATOR_SELF_TARGET, ErrorCode.TWO_FACTOR_NOT_ENABLED})
    @PostMapping("/users/{userId}/two-factor/reset")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void resetTwoFactor(@AuthenticationPrincipal AuthUser user, @PathVariable long userId,
            @Valid @RequestBody OperatorDto.ActionReq req) {
        actionService.resetTwoFactor(user.userId(), userId, req);
    }

    @Operation(summary = "회원 정지", description = COMMON
            + "기한 없이 정지하고 모든 세션을 종료한다. 그룹·스페이스의 지위와 자료는 그대로다 · 정지된 사람이 담당자인 스페이스의 "
            + "OWNER에게 알린다 · 다른 운영자 계정도 정지할 수 있고 자기 계정은 안 된다 · 정책 10.7")
    @ApiErrors({ErrorCode.OPERATOR_TWO_FACTOR_REQUIRED, ErrorCode.REAUTH_FAILED, ErrorCode.ACCOUNT_LOCKED,
            ErrorCode.OPERATOR_SELF_TARGET, ErrorCode.ALREADY_SUSPENDED, ErrorCode.ACCOUNT_NOT_ACTIVE})
    @PostMapping("/users/{userId}/suspension")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void suspend(@AuthenticationPrincipal AuthUser user, @PathVariable long userId,
            @Valid @RequestBody OperatorDto.ActionReq req) {
        actionService.suspend(user.userId(), userId, req);
    }

    @Operation(summary = "회원 정지 해제", description = COMMON + "해제하면 정지 전과 같이 쓸 수 있다. 해제는 알리지 않는다 · 정책 10.7")
    @ApiErrors({ErrorCode.OPERATOR_TWO_FACTOR_REQUIRED, ErrorCode.REAUTH_FAILED, ErrorCode.ACCOUNT_LOCKED,
            ErrorCode.NOT_SUSPENDED})
    @PostMapping("/users/{userId}/suspension/release")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void unsuspend(@AuthenticationPrincipal AuthUser user, @PathVariable long userId,
            @Valid @RequestBody OperatorDto.ActionReq req) {
        actionService.unsuspend(user.userId(), userId, req);
    }
}
