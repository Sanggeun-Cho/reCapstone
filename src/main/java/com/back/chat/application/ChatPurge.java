package com.back.chat.application;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

/**
 * 챗봇 데이터의 영구 삭제 (정책 6.2 제3항, 6.3 제3항). 영구 삭제 작업({@code PurgeServiceImpl})이 같은 트랜잭션에서 부른다.
 */
public interface ChatPurge {

    /** 리셋된 대화 기록을 두는 기간 (정책 6.3 제3항). 운영자 조회도 같은 기준을 쓴다 */
    Duration RESET_HISTORY_RETENTION = Duration.ofDays(90);

    /**
     * 스페이스들의 청크 → 할 일 → 대화 기록(리셋된 것 포함)을 지운다. 파일·문서·스페이스 행보다 먼저 불러야 한다.
     * 세 테이블은 {@code space_id} 일반 FK를 가지므로, 빠뜨리면 스페이스 행 삭제가 FK 위반으로 실패한다.
     */
    void deleteSpaces(List<Long> spaceIds);

    /** 리셋된 지 보관 기간(90일)이 지난 대화 기록을 지운다. 지운 행 수 */
    int deleteExpiredHistory(Instant now);
}
