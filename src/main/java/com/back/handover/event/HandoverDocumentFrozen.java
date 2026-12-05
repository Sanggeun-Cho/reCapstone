package com.back.handover.event;

/** 문서가 고정되었다. 커밋 뒤에 구독한다 (S6 임베딩). */
public record HandoverDocumentFrozen(long spaceId, long documentId) {
}
