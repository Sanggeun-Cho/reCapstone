package com.back.chat.application;

import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** 매시 정리 작업을 실행한다. 시각은 {@code app.embedding.reconcile-cron}으로 바꾸고, {@code -}로 끈다. */
@Component
@RequiredArgsConstructor
public class EmbeddingReconcileJob {

    private final EmbeddingReconcileService reconcileService;

    @Scheduled(cron = "${app.embedding.reconcile-cron:0 0 * * * *}", zone = "Asia/Seoul")
    public void run() {
        reconcileService.reconcile();
    }
}
