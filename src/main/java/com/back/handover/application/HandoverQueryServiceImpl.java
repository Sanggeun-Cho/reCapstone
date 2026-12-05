package com.back.handover.application;

import com.back.common.api.PageDto;
import com.back.handover.api.HandoverDto;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class HandoverQueryServiceImpl implements HandoverQueryService {

    @Override
    public PageDto.PageRes<HandoverDto.SummaryRes> list(long userId, long spaceId, int page, int size) {
        throw new UnsupportedOperationException("S5 구현 전");
    }

    @Override
    public HandoverDto.DetailRes detail(long userId, long handoverId) {
        throw new UnsupportedOperationException("S5 구현 전");
    }
}
