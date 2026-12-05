package com.back.handover.application;

import com.back.handover.api.HandoverDocumentDto;

/** 인수인계서 조회: 모듈 정보, 목록, 작성 중 문서, 문서 하나. */
public interface HandoverDocumentQueryService {

    HandoverDocumentDto.ModuleTypesRes moduleTypes();

    HandoverDocumentDto.ListRes list(long userId, long spaceId);

    HandoverDocumentDto.CurrentRes current(long userId, long spaceId);

    /** 작성 중 문서면 {@link HandoverDocumentDto.CurrentRes}, 고정 문서면 {@link HandoverDocumentDto.FrozenRes} */
    Object detail(long userId, long spaceId, long documentId);
}
