package com.back.handover.application;

import com.back.common.api.PageDto;
import com.back.handover.api.HandoverDto;

/** 인계 기록 조회 (정책 5.6). 그 스페이스를 볼 수 있는 사람이 본다. */
public interface HandoverQueryService {

    int MAX_PAGE_SIZE = 100;

    /** 스페이스의 인계 기록. 최신 시작 순. {@code page}는 1부터 센다. */
    PageDto.PageRes<HandoverDto.SummaryRes> list(long userId, long spaceId, int page, int size);

    HandoverDto.DetailRes detail(long userId, long handoverId);
}
