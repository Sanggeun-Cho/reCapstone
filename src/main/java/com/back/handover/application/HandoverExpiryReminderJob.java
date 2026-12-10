package com.back.handover.application;

import org.springframework.stereotype.Component;

/**
 * 만료 임박 알림 작업 (정책 11.1). 기한까지 {@code expiry-reminder-lead} 이하로 남은 진행 중 인계에
 * 그때 서명할 차례인 사람에게 한 번 알린다.
 */
@Component
public class HandoverExpiryReminderJob {

    /** 알린 인계 수 */
    public int run() {
        throw new UnsupportedOperationException("S7-b 구현 전");
    }
}
