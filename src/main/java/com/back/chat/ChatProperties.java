package com.back.chat;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 챗봇 질문 설정 (정책 6.1, 6.5). 정책 수치가 아니라 설정값이다. 비워 두면 기본값을 쓴다.
 *
 * @param contextSize 맥락으로 넣는 본인의 최근 대화 수 (정책 6.1 제5항)
 * @param topK 자료로 넘기는 가장 가까운 조각 수. 유사도 하한은 두지 않는다
 * @param timeout 모델 응답을 기다리는 시간
 * @param questionMax 질문 글자 수 상한
 */
@ConfigurationProperties("app.chat")
public record ChatProperties(Integer contextSize, Integer topK, Duration timeout, Integer questionMax) {

    public ChatProperties {
        contextSize = contextSize == null ? 5 : contextSize;
        topK = topK == null ? 8 : topK;
        timeout = timeout == null ? Duration.ofSeconds(120) : timeout;
        questionMax = questionMax == null ? 2000 : questionMax;
    }
}
