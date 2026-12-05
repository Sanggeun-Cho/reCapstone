package com.back.handover.application;

import com.back.handover.api.HandoverDocumentDto;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class HandoverDocumentServiceImpl implements HandoverDocumentService {

    @Override
    @Transactional
    public long create(long userId, long spaceId, HandoverDocumentDto.CreateReq req) {
        throw new UnsupportedOperationException("S4 구현 전");
    }

    @Override
    @Transactional
    public long save(long userId, long spaceId, HandoverDocumentDto.SaveReq req) {
        throw new UnsupportedOperationException("S4 구현 전");
    }

    @Override
    @Transactional
    public long importContent(long userId, long spaceId, HandoverDocumentDto.ImportReq req) {
        throw new UnsupportedOperationException("S4 구현 전");
    }
}
