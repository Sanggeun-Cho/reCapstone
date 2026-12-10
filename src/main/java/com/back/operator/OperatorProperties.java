package com.back.operator;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 운영자 설정 (정책 제10장).
 *
 * @param logRetention 운영 기록 보관 기간. 정책 수치(1년, 정책 10.4 제3항)이며 바꿀 때는 정책도 함께 고친다
 * @param bootstrap    첫 실행 때 만들 운영자 (정책 10.1 제2항). 환경변수 {@code OPERATOR_BOOTSTRAP_*}로 받는다
 */
@ConfigurationProperties("app.operator")
public record OperatorProperties(Duration logRetention, Bootstrap bootstrap) {

    public static final Duration DEFAULT_LOG_RETENTION = Duration.ofDays(365);

    public OperatorProperties {
        logRetention = logRetention == null ? DEFAULT_LOG_RETENTION : logRetention;
        bootstrap = bootstrap == null ? new Bootstrap(null, null, null) : bootstrap;
    }

    /** 비밀번호를 담으므로 {@code toString}에 값을 드러내지 않는다. */
    public record Bootstrap(String email, String password, String name) {

        @Override
        public String toString() {
            return "Bootstrap[email=" + (email == null || email.isEmpty() ? "" : "***") + ", password=***, name=" + name + "]";
        }
    }
}
