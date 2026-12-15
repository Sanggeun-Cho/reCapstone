package com.back.operator;

import java.time.Duration;
import java.time.ZoneId;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 운영자 설정 (정책 제10장).
 *
 * @param logRetention 운영 기록 보관 기간. 정책 수치(1년, 정책 10.4 제3항)이며 바꿀 때는 정책도 함께 고친다
 * @param bootstrap    첫 실행 때 만들 운영자 (정책 10.1 제2항). 환경변수 {@code OPERATOR_BOOTSTRAP_*}로 받는다
 * @param stats        운영 통계 설정 (정책 10.5)
 */
@ConfigurationProperties("app.operator")
public record OperatorProperties(Duration logRetention, Bootstrap bootstrap, Stats stats) {

    public static final Duration DEFAULT_LOG_RETENTION = Duration.ofDays(365);

    public OperatorProperties {
        logRetention = logRetention == null ? DEFAULT_LOG_RETENTION : logRetention;
        bootstrap = bootstrap == null ? new Bootstrap(null, null, null) : bootstrap;
        stats = stats == null ? new Stats(null) : stats;
    }

    /** @param zone 통계 버킷을 나누는 기준 시간대. 정책 10.5 제3항(한국 시간). 잘못된 값이면 기동이 실패한다 */
    public record Stats(ZoneId zone) {

        public static final ZoneId DEFAULT_ZONE = ZoneId.of("Asia/Seoul");

        public Stats {
            zone = zone == null ? DEFAULT_ZONE : zone;
        }
    }

    /** 비밀번호를 담으므로 {@code toString}에 값을 드러내지 않는다. */
    public record Bootstrap(String email, String password, String name) {

        @Override
        public String toString() {
            return "Bootstrap[email=" + (email == null || email.isEmpty() ? "" : "***") + ", password=***, name=" + name + "]";
        }
    }
}
