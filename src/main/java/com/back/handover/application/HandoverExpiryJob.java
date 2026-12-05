package com.back.handover.application;

import org.springframework.stereotype.Component;

/**
 * 만료된 진행 중 인계를 정리한다 (정책 5.5 제3항). 실행 주기는 {@code app.handover.expiry-cron}으로 바꾸고 {@code -}로 끈다.
 * 한 건이 실패해도 나머지는 계속한다.
 */
@Component
public class HandoverExpiryJob {

    /** 정리한 건수 */
    public int run() {
        throw new UnsupportedOperationException("S5 구현 전");
    }
}
