package com.back.handover.application;

import static com.back.handover.domain.HandoverRepository.SIGNING;

import com.back.handover.domain.HandoverRepository;
import java.time.Clock;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 만료된 진행 중 인계를 정리한다 (정책 5.5 제3항). 실행 주기는 {@code app.handover.expiry-cron}(기본 매시 정각)으로 바꾸고
 * {@code -}로 끈다. 건마다 짧은 트랜잭션에서 정리하고, 한 건이 실패해도 나머지는 계속한다.
 * 정리 전에도 진행 중 판정은 기한을 기준으로 하므로, 주기는 잠금 해제 시각에 영향을 주지 않는다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class HandoverExpiryJob {

    private final HandoverRepository handoverRepository;
    private final HandoverExpirer expirer;
    private final Clock clock;

    /** 정리한 건수 */
    @Scheduled(cron = "${app.handover.expiry-cron:0 0 * * * *}", zone = "Asia/Seoul")
    public int run() {
        int expired = 0;
        for (long handoverId : handoverRepository.findOverdueIds(clock.instant(), SIGNING)) {
            try {
                if (expirer.expire(handoverId)) {
                    expired++;
                }
            } catch (RuntimeException e) {
                log.error("인계 만료 정리 실패: handoverId={}", handoverId, e);
            }
        }
        if (expired > 0) {
            log.info("Expired handovers: {}", expired);
        }
        return expired;
    }
}
