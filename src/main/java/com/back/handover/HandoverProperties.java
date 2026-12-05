package com.back.handover;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 인계 설정 (정책 제5장). 값을 비워 두면 정책에 정한 기본값을 쓴다.
 *
 * @param expiry 인계 기한. 시작한 때부터 (정책 5.5 제1항)
 */
@ConfigurationProperties("app.handover")
public record HandoverProperties(Duration expiry) {

    public HandoverProperties {
        expiry = expiry == null ? Duration.ofDays(14) : expiry;
    }
}
