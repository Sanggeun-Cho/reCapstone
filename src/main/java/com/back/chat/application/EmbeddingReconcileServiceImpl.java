package com.back.chat.application;

import com.back.chat.EmbeddingProperties;
import com.back.handover.domain.HandoverDocument;
import jakarta.persistence.EntityManager;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 1시간 정리 작업 (정책 6.2 제1항, DESIGN_REVIEW.md 6.13). 이벤트로 놓친 것을 메우고, 참고 범위 밖 청크를 지운다.
 * 정상인 행은 건드리지 않는다(여러 번 돌려도 같다). 만든 할 일은 커밋 뒤 처리기의 폴링이 집는다.
 */
@Slf4j
@Service
@Transactional(readOnly = true)
@RequiredArgsConstructor
public class EmbeddingReconcileServiceImpl implements EmbeddingReconcileService {

    private final EntityManager em;
    private final Clock clock;
    private final EmbeddingProperties properties;

    @Override
    @Transactional
    public void reconcile() {
        Instant now = clock.instant();
        Timestamp at = Timestamp.from(now);
        // 휴지통 밖 파일인데 할 일이 없다: 덮어쓰기로 생긴 휴지통 항목을 복구한 경우 (복구는 이벤트를 내지 않는다)
        int files = em.createNativeQuery("""
                        INSERT INTO embedding_job (space_id, source_type, drive_item_id, status, attempts,
                                                   next_attempt_at, created_at, updated_at)
                        SELECT i.space_id, 'FILE', i.id, 'PENDING', 0, :now, :now, :now
                        FROM drive_item i JOIN space s ON s.id = i.space_id AND s.deleted_at IS NULL
                        WHERE i.type = 'FILE' AND i.deleted_at IS NULL
                          AND NOT EXISTS (SELECT 1 FROM embedding_job j WHERE j.drive_item_id = i.id)
                          AND NOT EXISTS (WITH RECURSIVE up AS (SELECT p.id, p.parent_id, p.trashed_at
                                                                FROM drive_item p WHERE p.id = i.id
                                                                UNION ALL
                                                                SELECT p.id, p.parent_id, p.trashed_at
                                                                FROM drive_item p JOIN up ON p.id = up.parent_id)
                                          SELECT 1 FROM up WHERE up.trashed_at IS NOT NULL)
                        ON CONFLICT DO NOTHING""")
                .setParameter("now", at)
                .executeUpdate();
        // 참고 범위의 문서(작성 중 문서와 스페이스마다 가장 최근 고정 문서)인데 할 일이 없거나 형식 버전이 다르다
        int documents = em.createNativeQuery("""
                        WITH scope AS (SELECT d.id, d.space_id FROM handover_document d
                                       JOIN space s ON s.id = d.space_id AND s.deleted_at IS NULL
                                       WHERE d.deleted_at IS NULL
                                         AND (d.status = 'DRAFT'
                                              OR d.id = (SELECT f.id FROM handover_document f
                                                         WHERE f.space_id = d.space_id AND f.status = 'FROZEN'
                                                           AND f.deleted_at IS NULL
                                                         ORDER BY f.frozen_at DESC, f.id DESC LIMIT 1)))
                        INSERT INTO embedding_job (space_id, source_type, document_id, status, attempts,
                                                   next_attempt_at, created_at, updated_at)
                        SELECT scope.space_id, 'DOCUMENT', scope.id, 'PENDING', 0, :now, :now, :now FROM scope
                        LEFT JOIN embedding_job j ON j.document_id = scope.id
                        WHERE j.id IS NULL
                           OR (j.status = 'DONE' AND j.source_version IS DISTINCT FROM :version)
                        ON CONFLICT (document_id) WHERE document_id IS NOT NULL
                        DO UPDATE SET status = 'PENDING', attempts = 0, next_attempt_at = :now,
                                      last_error_code = NULL, updated_at = :now""")
                .setParameter("now", at)
                .setParameter("version", HandoverDocument.SCHEMA_VERSION)
                .executeUpdate();
        // 처리 중에 멈춘 행 (서버가 죽은 경우)
        int stale = em.createNativeQuery("""
                        UPDATE embedding_job SET status = 'PENDING', next_attempt_at = :now, updated_at = :now
                        WHERE status = 'RUNNING' AND updated_at < :cutoff""")
                .setParameter("now", at)
                .setParameter("cutoff", Timestamp.from(now.minus(properties.runningTimeout())))
                .executeUpdate();
        // 최근이 아닌 고정 문서의 청크 (참고 범위 밖, 정책 9.6)
        int chunks = em.createNativeQuery("""
                        DELETE FROM knowledge_chunk c USING handover_document d
                        WHERE c.document_id = d.id AND d.status = 'FROZEN'
                          AND d.id <> (SELECT f.id FROM handover_document f
                                       WHERE f.space_id = d.space_id AND f.status = 'FROZEN' AND f.deleted_at IS NULL
                                       ORDER BY f.frozen_at DESC, f.id DESC LIMIT 1)""")
                .executeUpdate();
        if (files + documents + stale + chunks > 0) {
            log.info("Embedding reconcile: files={}, documents={}, stale={}, outOfScopeChunks={}", files, documents,
                    stale, chunks);
        }
    }
}
