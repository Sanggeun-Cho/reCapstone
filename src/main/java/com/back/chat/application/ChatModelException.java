package com.back.chat.application;

import java.time.Duration;
import org.jspecify.annotations.Nullable;

/**
 * 언어 모델 호출 실패 (정책 6.5). 상위 오류는 종류만 남기고, 본문이나 키는 담지 않는다.
 * 질문에서는 그대로 응답 상태가 되고, 자료 반영에서는 재시도 대상이 된다.
 */
public class ChatModelException extends RuntimeException {

    public enum Kind {
        /** 연결 실패, 5xx */
        UNAVAILABLE(503),
        /** 응답 시간 초과 */
        TIMEOUT(504),
        /** 상위 API의 요청 한도 초과 */
        RATE_LIMITED(429);

        private final int status;

        Kind(int status) {
            this.status = status;
        }

        public int status() {
            return status;
        }
    }

    private final Kind kind;
    private final @Nullable Duration retryAfter;

    public ChatModelException(Kind kind, @Nullable Duration retryAfter, @Nullable Throwable cause) {
        super("language model call failed: " + kind, cause);
        this.kind = kind;
        this.retryAfter = retryAfter;
    }

    public static ChatModelException unavailable() {
        return new ChatModelException(Kind.UNAVAILABLE, null, null);
    }

    public static ChatModelException timeout() {
        return new ChatModelException(Kind.TIMEOUT, null, null);
    }

    public static ChatModelException rateLimited(@Nullable Duration retryAfter) {
        return new ChatModelException(Kind.RATE_LIMITED, retryAfter, null);
    }

    public Kind kind() {
        return kind;
    }

    /** 상위 API가 알려 준 다시 시도할 때까지의 시간. 모르면 null */
    public @Nullable Duration retryAfter() {
        return retryAfter;
    }
}
