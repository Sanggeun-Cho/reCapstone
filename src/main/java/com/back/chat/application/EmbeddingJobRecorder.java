package com.back.chat.application;

import com.back.file.event.FileUploaded;
import com.back.handover.event.HandoverDocumentChanged;
import com.back.handover.event.HandoverDocumentFrozen;
import jakarta.persistence.EntityManager;
import java.sql.Timestamp;
import java.time.Clock;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * 자료 반영 아웃박스 (DESIGN_REVIEW.md 6.13). 업무 트랜잭션이 커밋되기 직전에 할 일 행을 같은 트랜잭션에 쓴다.
 * 업무가 롤백되면 할 일도 남지 않고, 커밋되면 서버가 바로 죽어도 할 일이 남는다.
 * 대상마다 한 행이다: 이미 있으면 대기({@code PENDING}, 시도 0)로 되돌린다. 커밋 뒤에는 처리기를 깨운다.
 */
@Component
@RequiredArgsConstructor
public class EmbeddingJobRecorder {

    private final EntityManager em;
    private final Clock clock;
    private final EmbeddingWorkerTrigger trigger;

    @TransactionalEventListener(phase = TransactionPhase.BEFORE_COMMIT)
    public void onFileUploaded(FileUploaded event) {
        upsert("FILE", "drive_item_id", event.spaceId(), event.fileId());
    }

    @TransactionalEventListener(phase = TransactionPhase.BEFORE_COMMIT)
    public void onDocumentChanged(HandoverDocumentChanged event) {
        upsert("DOCUMENT", "document_id", event.spaceId(), event.documentId());
    }

    @TransactionalEventListener(phase = TransactionPhase.BEFORE_COMMIT)
    public void onDocumentFrozen(HandoverDocumentFrozen event) {
        upsert("DOCUMENT", "document_id", event.spaceId(), event.documentId());
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT,
            classes = {FileUploaded.class, HandoverDocumentChanged.class, HandoverDocumentFrozen.class})
    public void wakeWorker() {
        trigger.wake();
    }

    private void upsert(String sourceType, String column, long spaceId, long sourceId) {
        Timestamp now = Timestamp.from(clock.instant());
        em.createNativeQuery("""
                        INSERT INTO embedding_job (space_id, source_type, %1$s, status, attempts, next_attempt_at,
                                                   created_at, updated_at)
                        VALUES (:spaceId, :sourceType, :sourceId, 'PENDING', 0, :now, :now, :now)
                        ON CONFLICT (%1$s) WHERE %1$s IS NOT NULL
                        DO UPDATE SET status = 'PENDING', attempts = 0, next_attempt_at = :now,
                                      last_error_code = NULL, updated_at = :now
                        """.formatted(column))
                .setParameter("spaceId", spaceId)
                .setParameter("sourceType", sourceType)
                .setParameter("sourceId", sourceId)
                .setParameter("now", now)
                .executeUpdate();
    }
}
