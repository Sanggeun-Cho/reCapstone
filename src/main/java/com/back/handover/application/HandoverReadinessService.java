package com.back.handover.application;

import com.back.handover.api.HandoverDocumentDto;

/** 인계 시작 전 확인 (정책 9.4). */
public interface HandoverReadinessService {

    /** 담당자·OWNER가 보는 시작 전 확인 */
    HandoverDocumentDto.ReadinessRes readiness(long userId, long spaceId);

    /** 권한 검사 없이 판정한다. S5 인계 시작이 스페이스를 잠근 뒤 부른다 */
    HandoverDocumentDto.ReadinessRes evaluate(long spaceId);
}
