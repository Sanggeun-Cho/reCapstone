package com.back.space.application;

import com.back.space.domain.SpaceDeletionRequestRepository;
import java.time.Clock;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 스페이스 삭제 요청 만료 작업 (정책 3.4 제4항, 11.1). 기한이 지난 대기 요청을 만료로 바꾸고 양쪽에 알린다.
 * 실행 주기는 {@code app.space.deletion-expiry-cron}(기본 매시 정각)으로 바꾸고 {@code -}로 끈다.
 * 건마다 짧은 트랜잭션에서 처리하고, 한 건이 실패해도 나머지는 계속한다 (선례 HandoverExpiryJob).
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class SpaceDeletionExpiryJob {

    private final SpaceDeletionRequestRepository requestRepository;
    private final SpaceDeletionExpirer expirer;
    private final Clock clock;

    /** 만료시킨 요청 수 */
    @Scheduled(cron = "${app.space.deletion-expiry-cron:0 0 * * * *}", zone = "Asia/Seoul")
    public int run() {
        int expired = 0;
        for (long requestId : requestRepository.findOverdueIds(clock.instant())) {
            try {
                if (expirer.expire(requestId)) {
                    expired++;
                }
            } catch (RuntimeException e) {
                log.error("삭제 요청 만료 처리 실패: requestId={}", requestId, e);
            }
        }
        if (expired > 0) {
            log.info("Expired space deletion requests: {}", expired);
        }
        return expired;
    }
}
