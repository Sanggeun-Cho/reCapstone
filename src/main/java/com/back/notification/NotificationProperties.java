package com.back.notification;

import java.time.Duration;
import java.time.ZoneId;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 알림 설정 (정책 제11장). 정책 수치(보관 90일, 만료 임박 24시간)는 기본값으로만 두고 이 한 곳에서 바꾼다.
 *
 * @param retention 알림 보관 기간 (정책 11.2 제3항)
 * @param zone 문구와 메일에 쓰는 시각의 시간대
 * @param expiryReminderLead 인계 기한보다 이만큼 앞서 만료 임박 알림을 만든다 (정책 11.1)
 * @param mailMaxAttempts 이 횟수만큼 실패하면 메일 할 일을 FAILED로 둔다
 * @param mailRetryBackoff 첫 실패 뒤의 대기. 실패할 때마다 두 배로 늘린다
 * @param mailPollInterval 메일 처리기가 남은 할 일을 찾는 간격
 * @param mailRunningTimeout 이보다 오래 RUNNING인 메일 할 일은 처리 중에 멈춘 것으로 본다
 * @param mailWorkerEnabled 메일 처리기(커밋 뒤 깨우기와 폴링)를 켠다
 */
@ConfigurationProperties("app.notification")
public record NotificationProperties(Duration retention, ZoneId zone, Duration expiryReminderLead,
        Integer mailMaxAttempts, Duration mailRetryBackoff, Duration mailPollInterval, Duration mailRunningTimeout,
        Boolean mailWorkerEnabled) {

    public NotificationProperties {
        retention = retention == null ? Duration.ofDays(90) : retention;
        zone = zone == null ? ZoneId.of("Asia/Seoul") : zone;
        expiryReminderLead = expiryReminderLead == null ? Duration.ofHours(24) : expiryReminderLead;
        mailMaxAttempts = mailMaxAttempts == null ? 5 : mailMaxAttempts;
        mailRetryBackoff = mailRetryBackoff == null ? Duration.ofMinutes(1) : mailRetryBackoff;
        mailPollInterval = mailPollInterval == null ? Duration.ofSeconds(30) : mailPollInterval;
        mailRunningTimeout = mailRunningTimeout == null ? Duration.ofMinutes(10) : mailRunningTimeout;
        mailWorkerEnabled = mailWorkerEnabled == null || mailWorkerEnabled;
    }
}
