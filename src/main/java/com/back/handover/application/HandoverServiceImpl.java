package com.back.handover.application;

import com.back.handover.api.HandoverDto;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class HandoverServiceImpl implements HandoverService {

    @Override
    @Transactional
    public HandoverDto.DetailRes start(long userId, long spaceId, HandoverDto.StartReq req) {
        throw new UnsupportedOperationException("S5 구현 전");
    }

    @Override
    @Transactional
    public HandoverDto.DetailRes sign(long userId, long handoverId, HandoverDto.SignReq req) {
        throw new UnsupportedOperationException("S5 구현 전");
    }

    @Override
    @Transactional
    public HandoverDto.DetailRes reject(long userId, long handoverId, HandoverDto.RejectReq req) {
        throw new UnsupportedOperationException("S5 구현 전");
    }
}
