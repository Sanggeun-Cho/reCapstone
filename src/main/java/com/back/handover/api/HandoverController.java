package com.back.handover.api;

import com.back.common.api.PageDto;
import com.back.common.error.ErrorCode;
import com.back.common.openapi.ApiErrors;
import com.back.common.openapi.ApiTags;
import com.back.common.security.AuthUser;
import com.back.handover.application.HandoverQueryService;
import com.back.handover.application.HandoverService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * 인계 절차 (정책 제5장). 담당자가 시작하고 인계자 → 인수자 → 관리자 순서로 서명한다.
 * 쓰기 요청은 바뀐 뒤의 인계 상세를 돌려준다.
 */
@Tag(name = ApiTags.HANDOVER)
@RestController
@RequiredArgsConstructor
public class HandoverController {

    private final HandoverService handoverService;
    private final HandoverQueryService queryService;

    @Operation(summary = "인계 시작",
            description = "호출: 담당자만 · 같은 그룹 멤버를 인수자로 지정한다. 휴지통이 비어 있고 시작 전 확인을 통과해야 하며, "
                    + "시작 시점의 인수인계서를 스냅샷으로 남긴다 · 정책 5.1, 5.2")
    @ApiErrors({ErrorCode.TRASH_NOT_EMPTY, ErrorCode.HANDOVER_NOT_READY, ErrorCode.HANDOVER_IN_PROGRESS,
            ErrorCode.NOT_GROUP_MEMBER})
    @PostMapping("/api/v1/spaces/{spaceId}/handovers")
    @ResponseStatus(HttpStatus.CREATED)
    public HandoverDto.DetailRes start(@AuthenticationPrincipal AuthUser user, @PathVariable long spaceId,
            @Valid @RequestBody HandoverDto.StartReq req) {
        return handoverService.start(user.userId(), spaceId, req);
    }

    /** 내 서명 차례. 무한 스크롤과 "더 보기"를 모두 커서로 한다 (DESIGN_REVIEW 6.14). */
    @Operation(summary = "내 서명 차례",
            description = "호출: 로그인한 이용자(본인 차례인 진행 중 인계. 관리자 차례는 지금의 OWNER) · 커서 페이징, "
                    + "정렬 선택(기본 기한이 가까운 순) · 정책 5.3")
    @GetMapping("/api/v1/users/me/signature-turns")
    public PageDto.CursorRes<HandoverDto.SignatureTurnRes> signatureTurns(@AuthenticationPrincipal AuthUser user,
            @RequestParam(defaultValue = "DEADLINE") HandoverDto.SignatureTurnSort sort,
            @RequestParam(required = false) Long cursor,
            @RequestParam(defaultValue = "20") @Min(1) @Max(HandoverQueryService.MAX_PAGE_SIZE) int size) {
        return queryService.signatureTurns(user.userId(), sort, cursor, size);
    }

    @Operation(summary = "인계 기록 목록", description = "호출: OWNER, 담당자, 인수자 · 최신 시작 순, 스냅샷 제외 · 정책 5.6")
    @GetMapping("/api/v1/spaces/{spaceId}/handovers")
    public PageDto.PageRes<HandoverDto.SummaryRes> list(@AuthenticationPrincipal AuthUser user,
            @PathVariable long spaceId,
            @RequestParam(defaultValue = "1") @Min(1) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(HandoverQueryService.MAX_PAGE_SIZE) int size) {
        return queryService.list(user.userId(), spaceId, page, size);
    }

    @Operation(summary = "인계 기록 상세", description = "호출: OWNER, 담당자, 인수자 · 서명 기록, 취소 정보, 스냅샷 · 정책 5.6")
    @GetMapping("/api/v1/handovers/{handoverId}")
    public HandoverDto.DetailRes detail(@AuthenticationPrincipal AuthUser user, @PathVariable long handoverId) {
        return queryService.detail(user.userId(), handoverId);
    }

    @Operation(summary = "서명",
            description = "호출: 그 차례의 서명자(관리자 차례는 지금의 OWNER) · 서명마다 본인 재확인 · 관리자 서명으로 완료되면 "
                    + "담당자가 인수자로 바뀌고 문서가 고정된다 · 정책 5.3, 7.5")
    @ApiErrors({ErrorCode.HANDOVER_NOT_YOUR_TURN, ErrorCode.HANDOVER_ENDED, ErrorCode.HANDOVER_EXPIRED,
            ErrorCode.REAUTH_FAILED, ErrorCode.ACCOUNT_LOCKED})
    @PostMapping("/api/v1/handovers/{handoverId}/signatures")
    public HandoverDto.DetailRes sign(@AuthenticationPrincipal AuthUser user, @PathVariable long handoverId,
            @Valid @RequestBody HandoverDto.SignReq req) {
        return handoverService.sign(user.userId(), handoverId, req);
    }

    @Operation(summary = "거부", description = "호출: 그 차례의 서명자 · 사유(1~500자)를 남기고 인계를 취소한다 · 정책 5.4")
    @ApiErrors({ErrorCode.HANDOVER_NOT_YOUR_TURN, ErrorCode.HANDOVER_ENDED, ErrorCode.HANDOVER_EXPIRED})
    @PostMapping("/api/v1/handovers/{handoverId}/rejections")
    public HandoverDto.DetailRes reject(@AuthenticationPrincipal AuthUser user, @PathVariable long handoverId,
            @Valid @RequestBody HandoverDto.RejectReq req) {
        return handoverService.reject(user.userId(), handoverId, req);
    }
}
