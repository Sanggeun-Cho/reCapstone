package com.back.chat.application;

import com.back.chat.EmbeddingProperties;
import jakarta.annotation.PreDestroy;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 처리기를 돌린다: 커밋 뒤에 바로 깨우고({@link #wake()}), {@code poll-interval}마다 폴링한다.
 * 한 서버 안에서는 처리기 하나만 돈다. 깨우는 동안 또 깨우면 한 번 더 돈다.
 * 테스트 설정은 끄고({@code worker-enabled=false}) 처리기를 직접 부른다.
 */
@Slf4j
@Component
public class EmbeddingWorkerTrigger {

    private final EmbeddingWorker worker;
    private final boolean enabled;
    private final ExecutorService executor = Executors.newSingleThreadExecutor(
            Thread.ofPlatform().name("embedding-worker").daemon().factory());
    private final AtomicBoolean queued = new AtomicBoolean();

    public EmbeddingWorkerTrigger(EmbeddingWorker worker, EmbeddingProperties properties) {
        this.worker = worker;
        this.enabled = properties.workerEnabled();
    }

    public void wake() {
        if (enabled && queued.compareAndSet(false, true)) {
            executor.execute(this::run);
        }
    }

    @Scheduled(fixedDelayString = "${app.embedding.poll-interval:PT5S}")
    public void poll() {
        wake();
    }

    private void run() {
        queued.set(false);
        try {
            worker.drain();
        } catch (RuntimeException e) {
            log.error("Embedding worker run failed", e);
        }
    }

    @PreDestroy
    void shutdown() {
        executor.shutdownNow();
    }
}
