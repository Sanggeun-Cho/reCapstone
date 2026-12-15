package com.back.operator.application;

import com.back.operator.api.OperatorStatsDto;
import java.time.LocalDate;
import org.jspecify.annotations.Nullable;

/**
 * 운영 통계 조회 (정책 10.5). 조회라서 운영 기록과 본인 재확인이 없다.
 */
public interface OperatorStatsQueryService {

    /** 지금 시점의 현황 */
    OperatorStatsDto.OverviewRes overview(long operatorId);

    /**
     * 기간별 추이. 값이 없으면 기본값을 쓴다: {@code unit} → {@code DAY}, {@code to} → 오늘(한국 날짜), {@code from} → {@code to − 29일}.
     */
    OperatorStatsDto.TrendsRes trends(long operatorId, OperatorStatsDto.@Nullable Unit unit, @Nullable LocalDate from,
            @Nullable LocalDate to);
}
