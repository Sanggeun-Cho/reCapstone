package com.back.handover.event;

/** 작성 중 문서가 생성·저장·불러오기로 바뀌었다. 커밋 뒤에 구독한다 (S6 임베딩). */
public record HandoverDocumentChanged(long spaceId, long documentId) {
}
