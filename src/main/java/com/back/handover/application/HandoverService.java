package com.back.handover.application;

import com.back.handover.api.HandoverDto;

/** 인계 절차: 시작, 서명, 거부 (정책 제5장). 응답은 쓰기 트랜잭션 안에서 만든 상세다. */
public interface HandoverService {

    HandoverDto.DetailRes start(long userId, long spaceId, HandoverDto.StartReq req);

    HandoverDto.DetailRes sign(long userId, long handoverId, HandoverDto.SignReq req);

    HandoverDto.DetailRes reject(long userId, long handoverId, HandoverDto.RejectReq req);
}
