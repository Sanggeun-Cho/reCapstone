package com.back.chat;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 자료 반영 설정 (정책 6.2). 비워 두면 기본값을 쓴다.
 *
 * @param maxAttempts 이 횟수만큼 실패하면 FAILED로 두고 더 시도하지 않는다
 * @param retryBackoff 첫 실패 뒤의 대기. 실패할 때마다 두 배로 늘린다
 * @param pollInterval 처리기가 남은 할 일을 찾는 간격
 * @param runningTimeout 이보다 오래 RUNNING인 행은 처리 중에 멈춘 것으로 본다
 * @param workerEnabled 처리기(커밋 뒤 깨우기와 폴링)를 켠다
 * @param chunkTokens 조각 하나의 토큰 상한 (근삿값)
 * @param chunkOverlap 앞 조각과 겹치는 토큰 수
 * @param extractTimeout 파일 하나의 글자 추출 시간 상한 (파서 자원 보호)
 */
@ConfigurationProperties("app.embedding")
public record EmbeddingProperties(Integer maxAttempts, Duration retryBackoff, Duration pollInterval,
        Duration runningTimeout, Boolean workerEnabled, Integer chunkTokens, Integer chunkOverlap,
        Duration extractTimeout) {

    public EmbeddingProperties {
        maxAttempts = maxAttempts == null ? 5 : maxAttempts;
        retryBackoff = retryBackoff == null ? Duration.ofSeconds(30) : retryBackoff;
        pollInterval = pollInterval == null ? Duration.ofSeconds(5) : pollInterval;
        runningTimeout = runningTimeout == null ? Duration.ofMinutes(30) : runningTimeout;
        workerEnabled = workerEnabled == null || workerEnabled;
        chunkTokens = chunkTokens == null ? 512 : chunkTokens;
        chunkOverlap = chunkOverlap == null ? 64 : chunkOverlap;
        extractTimeout = extractTimeout == null ? Duration.ofMinutes(2) : extractTimeout;
    }
}
