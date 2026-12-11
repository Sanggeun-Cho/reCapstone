package com.back.handover.application;

import com.back.common.api.PageDto;
import com.back.handover.api.HandoverDto;

/** 인계 기록 조회 (정책 5.6, 그 스페이스를 볼 수 있는 사람)와 내 서명 차례 조회 (정책 5.3 제8항, 로그인한 본인 것만). */
public interface HandoverQueryService {

    int MAX_PAGE_SIZE = 100;

    /** 스페이스의 인계 기록. 최신 시작 순. {@code page}는 1부터 센다. */
    PageDto.PageRes<HandoverDto.SummaryRes> list(long userId, long spaceId, int page, int size);

    HandoverDto.DetailRes detail(long userId, long handoverId);

    /** 내 서명 차례. 기본은 먼저 시작한 인계(기한이 먼저 오는 인계)부터, RECENT는 최근 시작부터. 본인 것만 읽는다. */
    PageDto.CursorRes<HandoverDto.SignatureTurnRes> signatureTurns(long userId, HandoverDto.SignatureTurnSort sort,
            Long cursor, int size);
}
