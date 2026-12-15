package com.back.operator.api;

import com.back.common.error.ErrorCode;
import com.back.common.openapi.ApiErrors;
import com.back.common.openapi.ApiTags;
import com.back.common.security.AuthUser;
import com.back.operator.application.OperatorStatsQueryService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.LocalDate;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = ApiTags.OPERATOR)
@RestController
@RequestMapping("/api/v1/operator/stats")
@RequiredArgsConstructor
public class OperatorStatsController {

    private final OperatorStatsQueryService statsService;

    @Operation(summary = "운영 현황", description = "호출: 운영자(2단계 인증 확인을 마친 세션) · 조회라 운영 기록·본인 재확인 없음 · "
            + "개수와 합계만 담고 지금 보관 중인 기록 기준 · 정책 10.5")
    @ApiErrors({ErrorCode.OPERATOR_TWO_FACTOR_REQUIRED})
    @GetMapping("/overview")
    public OperatorStatsDto.OverviewRes overview(@AuthenticationPrincipal AuthUser user) {
        return statsService.overview(user.userId());
    }

    @Operation(summary = "운영 추이", description = "호출: 운영자(2단계 인증 확인을 마친 세션) · 조회라 운영 기록·본인 재확인 없음 · "
            + "한국 날짜 기준 일·주(월요일 시작)·월 버킷, 빈 버킷도 0으로 채움 · 기본값은 오늘까지 30일·일 단위, 기간은 366일까지, "
            + "오늘 이후 날짜는 고를 수 없음 · 지금 보관 중인 기록 기준(영구 삭제된 기록은 과거 추이에서도 빠짐) · 정책 10.5")
    @ApiErrors({ErrorCode.OPERATOR_TWO_FACTOR_REQUIRED, ErrorCode.STATS_RANGE_INVALID})
    @GetMapping("/trends")
    public OperatorStatsDto.TrendsRes trends(@AuthenticationPrincipal AuthUser user,
            @Parameter(description = "버킷 단위. 기본 DAY") @RequestParam(required = false) OperatorStatsDto.Unit unit,
            @Parameter(description = "시작 날짜(한국 날짜, 포함). 기본은 to − 29일")
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @Parameter(description = "종료 날짜(한국 날짜, 포함). 기본은 오늘")
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return statsService.trends(user.userId(), unit, from, to);
    }
}
