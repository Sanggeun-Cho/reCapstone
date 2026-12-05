package com.back.handover.application;

import com.back.handover.api.HandoverDocumentDto;

/** 작성 중 문서의 생성, 저장, 불러오기·초기화. 쓰기 메서드는 문서 id를 돌려준다. */
public interface HandoverDocumentService {

    long create(long userId, long spaceId, HandoverDocumentDto.CreateReq req);

    long save(long userId, long spaceId, HandoverDocumentDto.SaveReq req);

    long importContent(long userId, long spaceId, HandoverDocumentDto.ImportReq req);
}
