package com.back.notification.application;

import com.back.notification.NotificationProperties;
import jakarta.annotation.PreDestroy;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 메일 처리기를 돌린다: 커밋 뒤에 바로 깨우고({@link #wake()}), {@code mail-poll-interval}마다 폴링한다.
 * 한 서버 안에서는 처리기 하나만 돈다 (선례 EmbeddingWorkerTrigger). 깨우는 동안 또 깨우면 한 번 더 돈다.
 * 테스트 설정은 끄고({@code mail-worker-enabled=false}) 처리기를 직접 부른다.
 */
@Slf4j
@Component
public class NotificationMailWorkerTrigger {

    private final NotificationMailWorker worker;
    private final boolean enabled;
    private final ExecutorService executor = Executors.newSingleThreadExecutor(
            Thread.ofPlatform().name("notification-mail-worker").daemon().factory());
    private final AtomicBoolean queued = new AtomicBoolean();

    public NotificationMailWorkerTrigger(NotificationMailWorker worker, NotificationProperties properties) {
        this.worker = worker;
        this.enabled = properties.mailWorkerEnabled();
    }

    public void wake() {
        if (enabled && queued.compareAndSet(false, true)) {
            executor.execute(this::run);
        }
    }

    @Scheduled(fixedDelayString = "${app.notification.mail-poll-interval:PT30S}")
    public void poll() {
        wake();
    }

    private void run() {
        queued.set(false);
        try {
            worker.drain();
        } catch (RuntimeException e) {
            log.error("Notification mail worker run failed", e);
        }
    }

    @PreDestroy
    void shutdown() {
        executor.shutdownNow();
    }
}
