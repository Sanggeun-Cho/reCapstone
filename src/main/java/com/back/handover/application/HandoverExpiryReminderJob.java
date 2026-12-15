package com.back.handover.application;

import com.back.handover.domain.HandoverRepository;
import com.back.notification.NotificationProperties;
import java.time.Clock;
import java.time.Instant;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 만료 임박 알림 작업 (정책 11.1). 기한까지 {@code expiry-reminder-lead} 이하로 남은 진행 중 인계에
 * 그때 서명할 차례인 사람에게 한 번 알린다. 실행 주기는 {@code app.notification.expiry-reminder-cron}(기본 10분마다)으로 바꾸고
 * {@code -}로 끈다. 건마다 짧은 트랜잭션에서 처리하고, 한 건이 실패해도 나머지는 계속한다 (선례 HandoverExpiryJob).
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class HandoverExpiryReminderJob {

    private final HandoverRepository handoverRepository;
    private final HandoverExpiryReminder reminder;
    private final NotificationProperties properties;
    private final Clock clock;

    /** 알린 인계 수 */
    @Scheduled(cron = "${app.notification.expiry-reminder-cron:0 */10 * * * *}", zone = "Asia/Seoul")
    public int run() {
        Instant now = clock.instant();
        int reminded = 0;
        for (long handoverId : handoverRepository.findExpiryReminderCandidates(now,
                now.plus(properties.expiryReminderLead()))) {
            try {
                if (reminder.remind(handoverId)) {
                    reminded++;
                }
            } catch (RuntimeException e) {
                log.error("만료 임박 알림 실패: handoverId={}", handoverId, e);
            }
        }
        if (reminded > 0) {
            log.info("Expiry reminders: {}", reminded);
        }
        return reminded;
    }
}
