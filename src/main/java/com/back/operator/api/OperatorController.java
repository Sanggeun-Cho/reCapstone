package com.back.operator.api;

import com.back.common.error.ErrorCode;
import com.back.common.openapi.ApiErrors;
import com.back.common.openapi.ApiTags;
import com.back.common.security.AuthUser;
import com.back.common.api.PageDto;
import com.back.group.api.GroupDto;
import com.back.handover.api.HandoverDto;
import com.back.operator.application.OperatorQueryService;
import com.back.operator.application.OperatorService;
import com.back.operator.domain.OperationAction;
import com.back.operator.domain.OperationTargetType;
import com.back.space.api.SpaceDto;
import com.back.user.domain.UserRole;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import org.jspecify.annotations.Nullable;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = ApiTags.OPERATOR)
@RestController
@RequestMapping("/api/v1/operator")
@RequiredArgsConstructor
public class OperatorController {

    private final OperatorService operatorService;
    private final OperatorQueryService queryService;

    @Operation(summary = "운영자 추가", description = "호출: 운영자(2단계 인증 확인을 마친 세션) · 본인 재확인 필요 · "
            + "추가한 이메일로 비밀번호 설정 링크(24시간, 한 번)를 보내고 운영 기록을 남긴다 · "
            + "비밀번호를 정하기 전의 운영자를 같은 이메일로 다시 추가하면 이전 계정을 치우고 새로 만든다 · 정책 10.3")
    @ApiErrors({ErrorCode.OPERATOR_TWO_FACTOR_REQUIRED, ErrorCode.REAUTH_FAILED, ErrorCode.ACCOUNT_LOCKED,
            ErrorCode.OPERATOR_EMAIL_IN_USE})
    @PostMapping("/operators")
    @ResponseStatus(HttpStatus.CREATED)
    public OperatorDto.AddRes add(@AuthenticationPrincipal AuthUser user, @Valid @RequestBody OperatorDto.AddReq req) {
        return operatorService.add(user.userId(), req);
    }

    // --- 운영 조회 (정책 10.6). 조회는 운영 기록에 남기지 않는다 ---

    private static final String QUERY = "호출: 운영자(2단계 인증 확인을 마친 세션) · ";

    @Operation(summary = "회원 목록", description = QUERY + "이메일·이름 일부로 찾는다(대소문자 무시) · 탈퇴한 계정은 빠진다 · "
            + "번호 내림차순 · 정책 10.6, 7.7 제3항")
    @ApiErrors({ErrorCode.OPERATOR_TWO_FACTOR_REQUIRED})
    @GetMapping("/users")
    public PageDto.PageRes<OperatorDto.UserRow> users(@AuthenticationPrincipal AuthUser user,
            @RequestParam(required = false) @Size(max = 100) @Nullable String q,
            @RequestParam(required = false) @Nullable UserRole role,
            @RequestParam(defaultValue = "1") @Min(1) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(OperatorQueryService.MAX_PAGE_SIZE) int size) {
        return queryService.users(user.userId(), q, role, page, size);
    }

    @Operation(summary = "회원 상세", description = QUERY + "탈퇴한 계정도 보인다 · 소속 그룹과 맡은 스페이스 · 정책 10.6")
    @ApiErrors({ErrorCode.OPERATOR_TWO_FACTOR_REQUIRED})
    @GetMapping("/users/{userId}")
    public OperatorDto.UserDetailRes user(@AuthenticationPrincipal AuthUser user, @PathVariable long userId) {
        return queryService.user(user.userId(), userId);
    }

    @Operation(summary = "그룹 목록", description = QUERY + "보관 중인 그룹 포함 · 이름 일부로 찾는다 · 번호 내림차순 · 정책 10.6")
    @ApiErrors({ErrorCode.OPERATOR_TWO_FACTOR_REQUIRED})
    @GetMapping("/groups")
    public PageDto.PageRes<OperatorDto.GroupRow> groups(@AuthenticationPrincipal AuthUser user,
            @RequestParam(required = false) @Size(max = 100) @Nullable String q,
            @RequestParam(defaultValue = "ALL") OperatorDto.GroupState state,
            @RequestParam(defaultValue = "1") @Min(1) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(OperatorQueryService.MAX_PAGE_SIZE) int size) {
        return queryService.groups(user.userId(), q, state, page, size);
    }

    @Operation(summary = "그룹 상세", description = QUERY + "보관 중인 그룹 포함 · 멤버 전부와 스페이스 전부, 복구 기한 · 정책 10.6, 2.6")
    @ApiErrors({ErrorCode.OPERATOR_TWO_FACTOR_REQUIRED})
    @GetMapping("/groups/{groupId}")
    public OperatorDto.GroupDetailRes group(@AuthenticationPrincipal AuthUser user, @PathVariable long groupId) {
        return queryService.group(user.userId(), groupId);
    }

    @Operation(summary = "그룹 멤버 이력", description = QUERY + "최근 순 · 정책 10.6, 2.3")
    @ApiErrors({ErrorCode.OPERATOR_TWO_FACTOR_REQUIRED})
    @GetMapping("/groups/{groupId}/member-history")
    public PageDto.PageRes<GroupDto.HistoryRes> memberHistory(@AuthenticationPrincipal AuthUser user,
            @PathVariable long groupId,
            @RequestParam(defaultValue = "1") @Min(1) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(OperatorQueryService.MAX_PAGE_SIZE) int size) {
        return queryService.memberHistory(user.userId(), groupId, page, size);
    }

    @Operation(summary = "스페이스 상세", description = QUERY + "보관 중인 스페이스 포함 · 담당자와 진행 중인 인계 · 정책 10.6")
    @ApiErrors({ErrorCode.OPERATOR_TWO_FACTOR_REQUIRED})
    @GetMapping("/spaces/{spaceId}")
    public OperatorDto.SpaceDetailRes space(@AuthenticationPrincipal AuthUser user, @PathVariable long spaceId) {
        return queryService.space(user.userId(), spaceId);
    }

    @Operation(summary = "담당자 변경 이력", description = QUERY + "최근 순 · 정책 10.6, 3.2")
    @ApiErrors({ErrorCode.OPERATOR_TWO_FACTOR_REQUIRED})
    @GetMapping("/spaces/{spaceId}/assignment-changes")
    public PageDto.PageRes<SpaceDto.AssignmentChangeRes> assignmentChanges(@AuthenticationPrincipal AuthUser user,
            @PathVariable long spaceId,
            @RequestParam(defaultValue = "1") @Min(1) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(OperatorQueryService.MAX_PAGE_SIZE) int size) {
        return queryService.assignmentChanges(user.userId(), spaceId, page, size);
    }

    @Operation(summary = "인계 목록", description = QUERY + "ONGOING: 진행 중인 인계를 기한 이른 순 · ALL: 모든 인계를 최근 순, "
            + "보관 중인 대상 포함 · 기한이 지난 인계는 취소(기한 만료)로 보인다 · 정책 10.6, 5.5")
    @ApiErrors({ErrorCode.OPERATOR_TWO_FACTOR_REQUIRED})
    @GetMapping("/handovers")
    public PageDto.PageRes<OperatorDto.HandoverRow> handovers(@AuthenticationPrincipal AuthUser user,
            @RequestParam(defaultValue = "ONGOING") OperatorDto.HandoverState state,
            @RequestParam(defaultValue = "1") @Min(1) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(OperatorQueryService.MAX_PAGE_SIZE) int size) {
        return queryService.handovers(user.userId(), state, page, size);
    }

    @Operation(summary = "스페이스의 인계 기록", description = QUERY + "인계 기록 목록과 같은 형식 · 정책 10.6, 5.6")
    @ApiErrors({ErrorCode.OPERATOR_TWO_FACTOR_REQUIRED})
    @GetMapping("/spaces/{spaceId}/handovers")
    public PageDto.PageRes<HandoverDto.SummaryRes> spaceHandovers(@AuthenticationPrincipal AuthUser user,
            @PathVariable long spaceId,
            @RequestParam(defaultValue = "1") @Min(1) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(OperatorQueryService.MAX_PAGE_SIZE) int size) {
        return queryService.spaceHandovers(user.userId(), spaceId, page, size);
    }

    @Operation(summary = "인계 기록 상세", description = QUERY + "인계 기록 상세와 같은 형식, 스냅샷 포함 · 정책 10.6, 5.6")
    @ApiErrors({ErrorCode.OPERATOR_TWO_FACTOR_REQUIRED})
    @GetMapping("/handovers/{handoverId}")
    public HandoverDto.DetailRes handover(@AuthenticationPrincipal AuthUser user, @PathVariable long handoverId) {
        return queryService.handover(user.userId(), handoverId);
    }

    @Operation(summary = "지워진 대화 기록", description = QUERY + "담당자가 바뀌어 지워진 대화 기록만, 지워진 때부터 90일 · "
            + "질문 최근 순 · 정책 10.6, 6.3 제3항")
    @ApiErrors({ErrorCode.OPERATOR_TWO_FACTOR_REQUIRED})
    @GetMapping("/spaces/{spaceId}/chat-archives")
    public PageDto.PageRes<OperatorDto.ChatArchiveRes> chatArchives(@AuthenticationPrincipal AuthUser user,
            @PathVariable long spaceId,
            @RequestParam(required = false) @Nullable Long userId,
            @RequestParam(defaultValue = "1") @Min(1) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(OperatorQueryService.MAX_PAGE_SIZE) int size) {
        return queryService.chatArchives(user.userId(), spaceId, userId, page, size);
    }

    @Operation(summary = "운영 기록", description = QUERY + "운영자·작업·대상·기간(양 끝 포함)으로 거른다 · 대상 번호는 대상 종류와 함께만 · "
            + "보관 기간(1년)이 지난 기록은 빠진다 · 최근 순 · 정책 10.4, 10.6")
    @ApiErrors({ErrorCode.OPERATOR_TWO_FACTOR_REQUIRED})
    @GetMapping("/operation-logs")
    public PageDto.PageRes<OperatorDto.OperationLogRes> operationLogs(@AuthenticationPrincipal AuthUser user,
            @RequestParam(required = false) @Nullable Long operatorId,
            @RequestParam(required = false) @Nullable OperationAction action,
            @RequestParam(required = false) @Nullable OperationTargetType targetType,
            @RequestParam(required = false) @Nullable Long targetId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) @Nullable Instant from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) @Nullable Instant to,
            @RequestParam(defaultValue = "1") @Min(1) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(OperatorQueryService.MAX_PAGE_SIZE) int size) {
        return queryService.operationLogs(user.userId(),
                new OperatorDto.LogFilter(operatorId, action, targetType, targetId, from, to), page, size);
    }
}
