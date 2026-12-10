package com.back.notification.application;

import com.back.notification.NotificationProperties;
import org.springframework.stereotype.Component;

/**
 * 메일 처리기를 돌린다: 커밋 뒤에 바로 깨우고({@link #wake()}), {@code mail-poll-interval}마다 폴링한다.
 * 한 서버 안에서는 처리기 하나만 돈다 (선례 EmbeddingWorkerTrigger). 테스트 설정은 끄고 처리기를 직접 부른다.
 */
@Component
public class NotificationMailWorkerTrigger {

    public NotificationMailWorkerTrigger(NotificationMailWorker worker, NotificationProperties properties) {
    }

    public void wake() {
        throw new UnsupportedOperationException("S7-b 구현 전");
    }
}
