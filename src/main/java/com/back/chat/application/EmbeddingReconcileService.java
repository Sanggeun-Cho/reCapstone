package com.back.chat.application;

/**
 * 자료 반영 정리 작업 (정책 6.2 제1항: 반영되지 않은 자료는 1시간마다 다시 확인한다).
 * 이벤트로 놓친 것(덮어쓰기로 생긴 휴지통 항목의 복구, 형식 버전 변경, 처리 중에 멈춘 행)을 메우고, 참고 범위에서 벗어난 청크를 지운다.
 */
public interface EmbeddingReconcileService {

    void reconcile();
}
