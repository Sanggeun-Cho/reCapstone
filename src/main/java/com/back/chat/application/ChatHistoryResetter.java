package com.back.chat.application;

import java.time.Instant;

/**
 * 담당자가 바뀔 때 이전 담당자의 대화 기록을 리셋한다 (정책 6.3 제2항). 인계 완료와 긴급 재지정 트랜잭션 안에서 부른다.
 * 리셋한 기록은 {@code deleted_at}을 넣어 화면과 맥락에서 빼고, 90일 보관한다 (정책 6.3 제3항).
 */
public interface ChatHistoryResetter {

    void reset(long spaceId, long previousAssigneeId, Instant now);
}
