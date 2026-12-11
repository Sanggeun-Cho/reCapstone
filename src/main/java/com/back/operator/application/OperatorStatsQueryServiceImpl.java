package com.back.operator.application;

import com.back.operator.api.OperatorStatsDto;
import java.time.LocalDate;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class OperatorStatsQueryServiceImpl implements OperatorStatsQueryService {

    @Override
    public OperatorStatsDto.OverviewRes overview(long operatorId) {
        throw new UnsupportedOperationException("S8-c 구현 전");
    }

    @Override
    public OperatorStatsDto.TrendsRes trends(long operatorId, OperatorStatsDto.@Nullable Unit unit,
            @Nullable LocalDate from, @Nullable LocalDate to) {
        throw new UnsupportedOperationException("S8-c 구현 전");
    }
}
