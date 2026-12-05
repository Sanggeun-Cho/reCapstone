package com.back.chat.application;

import com.back.chat.EmbeddingProperties;
import com.back.file.domain.DriveItem;
import com.back.file.domain.DriveItemRepository;
import com.back.file.storage.FileStorage;
import com.back.file.storage.StorageException;
import com.back.handover.application.DocumentContentCodec;
import com.back.handover.domain.DocumentModule;
import com.back.handover.domain.HandoverDocument;
import com.back.handover.domain.HandoverDocumentRepository;
import com.back.handover.domain.ModuleTextRenderer;
import jakarta.persistence.EntityManager;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 저장소 읽기와 임베딩 호출은 트랜잭션 밖에서 하고, 결과는 짧은 트랜잭션에서 반영한다.
 * 외부 호출 동안 DB 커넥션을 쥐지 않기 위해 클래스 수준 트랜잭션을 두지 않는다.
 * <p>
 * 처리기는 메모리 상태 없이 할 일 테이블만 보고 일한다. 반영하는 동안 대상이 다시 바뀌어 할 일이 대기로 되돌아갔으면
 * 결과를 버린다(다음 처리가 새 내용으로 반영한다).
 */
@Slf4j
@Service
@Transactional(propagation = Propagation.NOT_SUPPORTED)
public class EmbeddingWorkerImpl implements EmbeddingWorker {

    /** 임베딩 요청 한 번에 묶는 조각 수 */
    static final int EMBED_BATCH = 32;

    /** 실패 종류 (정책 6.2 제2항 반영 상태의 {@code errorCode}) */
    enum Failure {
        TEXT_EXTRACTION_FAILED, STORAGE_READ_FAILED, EMBEDDING_FAILED, EMPTY_TEXT
    }

    private final EntityManager em;
    private final TransactionTemplate tx;
    private final Clock clock;
    private final EmbeddingProperties properties;
    private final DriveItemRepository itemRepository;
    private final HandoverDocumentRepository documentRepository;
    private final DocumentContentCodec codec;
    private final FileStorage storage;
    private final FileTextExtractor extractor;
    private final OpenAiCompatibleClient client;
    private final TextChunker chunker;
    /** 해시에 넣어, 모델이나 조각 크기가 바뀌면 같은 내용도 다시 반영한다 */
    private final String fingerprint;

    public EmbeddingWorkerImpl(EntityManager em, PlatformTransactionManager transactionManager, Clock clock,
            EmbeddingProperties properties, DriveItemRepository itemRepository,
            HandoverDocumentRepository documentRepository, DocumentContentCodec codec, FileStorage storage,
            FileTextExtractor extractor, OpenAiCompatibleClient client,
            @Value("${spring.ai.openai.embedding.options.model:bge-m3}") String embeddingModel) {
        this.em = em;
        this.tx = new TransactionTemplate(transactionManager);
        this.clock = clock;
        this.properties = properties;
        this.itemRepository = itemRepository;
        this.documentRepository = documentRepository;
        this.codec = codec;
        this.storage = storage;
        this.extractor = extractor;
        this.client = client;
        this.chunker = new TextChunker(properties.chunkTokens(), properties.chunkOverlap());
        this.fingerprint = embeddingModel + "|" + properties.chunkTokens() + "|" + properties.chunkOverlap() + "|";
    }

    @Override
    public Optional<Long> claim() {
        Timestamp now = Timestamp.from(clock.instant());
        List<?> claimed = tx.execute(status -> em.createNativeQuery("""
                        UPDATE embedding_job SET status = 'RUNNING', attempts = attempts + 1, updated_at = :now
                        WHERE id = (SELECT id FROM embedding_job
                                    WHERE status = 'PENDING' AND next_attempt_at <= :now
                                    ORDER BY next_attempt_at, id
                                    LIMIT 1 FOR UPDATE SKIP LOCKED)
                        RETURNING id""")
                .setParameter("now", now)
                .getResultList());
        return claimed == null || claimed.isEmpty() ? Optional.empty()
                : Optional.of(((Number) claimed.getFirst()).longValue());
    }

    @Override
    public int drain() {
        int processed = 0;
        for (Optional<Long> job = claim(); job.isPresent(); job = claim()) {
            process(job.get());
            processed++;
        }
        return processed;
    }

    private void process(long jobId) {
        Job job = loadJob(jobId);
        if (job == null) {
            return;
        }
        try {
            if (job.itemId() != null) {
                processFile(job);
            } else {
                processDocument(job);
            }
        } catch (ChatModelException e) {
            retryLater(job, Failure.EMBEDDING_FAILED);
        } catch (StorageException e) {
            log.warn("Storage read failed for embedding job {}", jobId);
            retryLater(job, Failure.STORAGE_READ_FAILED);
        } catch (RuntimeException e) {
            // 예상하지 못한 오류도 할 일을 RUNNING에 두지 않고 재시도 규칙을 따른다. 원인은 로그로 남긴다
            log.error("Embedding job {} failed unexpectedly", jobId, e);
            retryLater(job, Failure.EMBEDDING_FAILED);
        }
    }

    // --- 파일 ---

    private void processFile(Job job) {
        DriveItem item = itemRepository.findById(job.itemId()).orElse(null);
        if (item == null || !item.isFile() || !isLive(item.getId())) {
            // 휴지통·삭제된 스페이스의 파일은 반영하지 않는다. 복구되면 정리 작업이 할 일을 다시 만든다
            tx.executeWithoutResult(status -> deleteJobIfRunning(job.id()));
            return;
        }
        if (!extractor.supports(item.getName(), item.getDetectedType())) {
            finishWithoutChunks(job, "UNSUPPORTED", null);
            return;
        }
        FileTextExtractor.Extraction extraction;
        try (InputStream content = storage.open(item.getStorageKey())) {
            extraction = extractor.extract(item.getName(), item.getDetectedType(), content);
        } catch (IOException e) {
            throw new StorageException(e);
        }
        switch (extraction.outcome()) {
            case UNSUPPORTED -> finishWithoutChunks(job, "UNSUPPORTED", null);
            case EMPTY_TEXT -> finishWithoutChunks(job, "FAILED", Failure.EMPTY_TEXT);
            case TEXT_EXTRACTION_FAILED -> finishWithoutChunks(job, "FAILED", Failure.TEXT_EXTRACTION_FAILED);
            case TEXT -> reflectFile(job, item.getId(), extraction.text());
        }
    }

    private void reflectFile(Job job, long itemId, String text) {
        String hash = hash(text);
        if (hash.equals(job.sourceHash()) && countChunks("drive_item_id", itemId) > 0) {
            tx.executeWithoutResult(status -> markDone(job.id(), hash, null));
            return;
        }
        List<String> pieces = chunker.split(text).stream().map(TextChunker.Chunk::text).toList();
        List<float[]> vectors = embed(pieces);
        tx.executeWithoutResult(status -> {
            if (!lockRunning(job.id())) {
                return;
            }
            if (!isLive(itemId)) {
                // 처리하는 동안 휴지통으로 갔다. 결과를 버린다 (KNW-15)
                deleteJob(job.id());
                return;
            }
            em.createNativeQuery("DELETE FROM knowledge_chunk WHERE drive_item_id = :id")
                    .setParameter("id", itemId).executeUpdate();
            for (int i = 0; i < pieces.size(); i++) {
                insertChunk(job.spaceId(), "FILE", itemId, null, null, i, pieces.get(i), hash(pieces.get(i)),
                        vectors.get(i));
            }
            markDone(job.id(), hash, null);
        });
    }

    /** 휴지통(자신이나 상위 폴더)에 없고, 스페이스가 삭제되지 않았다 */
    private boolean isLive(long itemId) {
        Object live = em.createNativeQuery("""
                        WITH RECURSIVE up AS (SELECT id, space_id, parent_id, trashed_at FROM drive_item WHERE id = :id
                                              UNION ALL
                                              SELECT p.id, p.space_id, p.parent_id, p.trashed_at
                                              FROM drive_item p JOIN up ON p.id = up.parent_id)
                        SELECT count(*) > 0 AND bool_and(up.trashed_at IS NULL)
                               AND bool_and(s.deleted_at IS NULL)
                        FROM up JOIN space s ON s.id = up.space_id""")
                .setParameter("id", itemId)
                .getSingleResult();
        return Boolean.TRUE.equals(live);
    }

    /** 반영할 내용이 없는 결과(지원하지 않음, 글자 없음, 추출 실패). 다시 시도해도 같으므로 재시도하지 않는다 */
    private void finishWithoutChunks(Job job, String status, @Nullable Failure failure) {
        tx.executeWithoutResult(s -> {
            if (!lockRunning(job.id())) {
                return;
            }
            em.createNativeQuery("DELETE FROM knowledge_chunk WHERE drive_item_id = :id")
                    .setParameter("id", job.itemId()).executeUpdate();
            em.createNativeQuery("""
                            UPDATE embedding_job SET status = :status, last_error_code = :code, source_hash = NULL,
                                                     updated_at = :now
                            WHERE id = :id""")
                    .setParameter("status", status)
                    .setParameter("code", failure == null ? null : failure.name())
                    .setParameter("now", Timestamp.from(clock.instant()))
                    .setParameter("id", job.id())
                    .executeUpdate();
        });
    }

    // --- 인수인계서 ---

    private void processDocument(Job job) {
        HandoverDocument document = documentRepository.findById(job.documentId()).orElse(null);
        if (document == null || !document.isDraft() && !isLatestFrozen(document)) {
            // 참고 범위 밖(지워졌거나 최근이 아닌 고정 문서)이면 청크를 지운다 (정책 9.6)
            tx.executeWithoutResult(status -> {
                if (lockRunning(job.id())) {
                    deleteDocumentChunks(job.documentId());
                    markDone(job.id(), null, null);
                }
            });
            return;
        }
        boolean outdated = job.sourceVersion() == null || job.sourceVersion() != document.getSchemaVersion();
        Map<String, String> stored = outdated ? Map.of() : storedModuleHashes(document.getId());
        Map<String, String> texts = new LinkedHashMap<>();
        for (DocumentModule module : codec.fromJson(document.getContent())) {
            texts.put(module.id().toString(), ModuleTextRenderer.render(module));
        }

        List<String> changedModules = new ArrayList<>();
        List<String> pieces = new ArrayList<>();
        List<String> pieceModules = new ArrayList<>();
        Map<String, String> hashes = new LinkedHashMap<>();
        for (Map.Entry<String, String> module : texts.entrySet()) {
            String hash = hash(module.getValue());
            hashes.put(module.getKey(), hash);
            if (!hash.equals(stored.get(module.getKey()))) {
                changedModules.add(module.getKey());
                for (String piece : modulePieces(module.getValue())) {
                    pieces.add(piece);
                    pieceModules.add(module.getKey());
                }
            }
        }
        List<float[]> vectors = embed(pieces);
        String documentHash = hash(String.join(",", hashes.values()));

        tx.executeWithoutResult(status -> {
            if (!lockRunning(job.id())) {
                return;
            }
            long documentId = document.getId();
            // 사라진 모듈과 바뀐 모듈의 청크를 지우고, 바뀐 모듈은 조각 전부를 새로 넣는다
            for (String moduleId : stored.keySet()) {
                if (!texts.containsKey(moduleId)) {
                    deleteModuleChunks(documentId, moduleId);
                }
            }
            if (outdated) {
                deleteDocumentChunks(documentId);
            }
            for (String moduleId : changedModules) {
                deleteModuleChunks(documentId, moduleId);
            }
            int[] index = new int[1];
            String previous = null;
            for (int i = 0; i < pieces.size(); i++) {
                String moduleId = pieceModules.get(i);
                index[0] = moduleId.equals(previous) ? index[0] + 1 : 0;
                previous = moduleId;
                insertChunk(job.spaceId(), "DOCUMENT", null, documentId, moduleId, index[0], pieces.get(i),
                        hashes.get(moduleId), vectors.get(i));
            }
            if (!document.isDraft()) {
                // 이 문서가 가장 최근 고정 문서다. 같은 스페이스의 이전 고정 문서 청크는 참고 범위 밖이다
                em.createNativeQuery("""
                                DELETE FROM knowledge_chunk c USING handover_document d
                                WHERE c.document_id = d.id AND d.space_id = :spaceId AND d.status = 'FROZEN'
                                  AND d.id <> :documentId""")
                        .setParameter("spaceId", job.spaceId())
                        .setParameter("documentId", documentId)
                        .executeUpdate();
            }
            markDone(job.id(), documentHash, document.getSchemaVersion());
        });
    }

    /**
     * 모듈 텍스트를 조각으로 나눈다. 길면 머리말 줄(모듈 이름과 제목)을 뺀 나머지를 나누고, 조각마다 머리말을 붙인다.
     */
    private List<String> modulePieces(String text) {
        int max = properties.chunkTokens();
        if (TextChunker.estimateTokens(text) <= max) {
            return List.of(text);
        }
        int newline = text.indexOf('\n');
        String header = newline < 0 ? "" : text.substring(0, newline);
        int budget = max - TextChunker.estimateTokens(header);
        if (newline < 0 || budget <= properties.chunkOverlap()) {
            return chunker.split(text).stream().map(TextChunker.Chunk::text).toList();
        }
        return new TextChunker(budget, properties.chunkOverlap()).split(text.substring(newline + 1)).stream()
                .map(chunk -> header + "\n" + chunk.text())
                .toList();
    }

    private boolean isLatestFrozen(HandoverDocument document) {
        List<?> latest = em.createNativeQuery("""
                        SELECT id FROM handover_document
                        WHERE space_id = :spaceId AND status = 'FROZEN' AND deleted_at IS NULL
                        ORDER BY frozen_at DESC, id DESC LIMIT 1""")
                .setParameter("spaceId", document.getSpaceId())
                .getResultList();
        return !latest.isEmpty() && ((Number) latest.getFirst()).longValue() == document.getId();
    }

    @SuppressWarnings("unchecked")
    private Map<String, String> storedModuleHashes(long documentId) {
        Map<String, String> hashes = new LinkedHashMap<>();
        List<Object[]> rows = em.createNativeQuery("""
                        SELECT DISTINCT module_id::text, content_hash FROM knowledge_chunk WHERE document_id = :id""")
                .setParameter("id", documentId)
                .getResultList();
        for (Object[] row : rows) {
            hashes.put((String) row[0], (String) row[1]);
        }
        return hashes;
    }

    private void deleteModuleChunks(long documentId, String moduleId) {
        em.createNativeQuery("DELETE FROM knowledge_chunk WHERE document_id = :id AND module_id = CAST(:module AS uuid)")
                .setParameter("id", documentId)
                .setParameter("module", moduleId)
                .executeUpdate();
    }

    private void deleteDocumentChunks(long documentId) {
        em.createNativeQuery("DELETE FROM knowledge_chunk WHERE document_id = :id")
                .setParameter("id", documentId).executeUpdate();
    }

    // --- 공통 ---

    private List<float[]> embed(List<String> pieces) {
        List<float[]> vectors = new ArrayList<>();
        for (int from = 0; from < pieces.size(); from += EMBED_BATCH) {
            vectors.addAll(client.embed(pieces.subList(from, Math.min(from + EMBED_BATCH, pieces.size()))));
        }
        return vectors;
    }

    /** null이 올 수 있는 매개변수(파일·문서 id, 모듈 id)는 SQL에서 CAST로 타입을 준다 */
    private void insertChunk(long spaceId, String sourceType, @Nullable Long itemId, @Nullable Long documentId,
            @Nullable String moduleId, int index, String content, String contentHash, float[] vector) {
        em.createNativeQuery("""
                        INSERT INTO knowledge_chunk (space_id, source_type, drive_item_id, document_id, module_id,
                                                     chunk_index, content, content_hash, embedding, created_at)
                        VALUES (:spaceId, :sourceType, CAST(:itemId AS bigint), CAST(:documentId AS bigint),
                                CAST(:moduleId AS uuid), :index,
                                :content, :contentHash, CAST(:embedding AS vector), :now)""")
                .setParameter("spaceId", spaceId)
                .setParameter("sourceType", sourceType)
                .setParameter("itemId", itemId)
                .setParameter("documentId", documentId)
                .setParameter("moduleId", moduleId)
                .setParameter("index", index)
                .setParameter("content", content)
                .setParameter("contentHash", contentHash)
                .setParameter("embedding", VectorLiteral.of(vector))
                .setParameter("now", Timestamp.from(clock.instant()))
                .executeUpdate();
    }

    private long countChunks(String column, long id) {
        return ((Number) em.createNativeQuery("SELECT count(*) FROM knowledge_chunk WHERE " + column + " = :id")
                .setParameter("id", id).getSingleResult()).longValue();
    }

    /** 할 일이 아직 이 처리기의 것(RUNNING)인지 잠가서 확인한다. 그 사이 다시 대기로 돌아갔으면 결과를 버린다 */
    private boolean lockRunning(long jobId) {
        List<?> rows = em.createNativeQuery("SELECT status FROM embedding_job WHERE id = :id FOR UPDATE")
                .setParameter("id", jobId).getResultList();
        return !rows.isEmpty() && "RUNNING".equals(rows.getFirst());
    }

    private void markDone(long jobId, @Nullable String sourceHash, @Nullable Integer sourceVersion) {
        em.createNativeQuery("""
                        UPDATE embedding_job SET status = 'DONE', last_error_code = NULL, source_hash = CAST(:hash AS varchar),
                                                 source_version = CAST(:version AS integer), updated_at = :now
                        WHERE id = :id""")
                .setParameter("hash", sourceHash)
                .setParameter("version", sourceVersion)
                .setParameter("now", Timestamp.from(clock.instant()))
                .setParameter("id", jobId)
                .executeUpdate();
    }

    private void deleteJobIfRunning(long jobId) {
        if (lockRunning(jobId)) {
            deleteJob(jobId);
        }
    }

    private void deleteJob(long jobId) {
        em.createNativeQuery("DELETE FROM embedding_job WHERE id = :id").setParameter("id", jobId).executeUpdate();
    }

    /**
     * 다시 해 볼 만한 실패. 실패할 때마다 대기 시간을 두 배로 늘리고, {@code max-attempts}번 실패하면 FAILED로 둔다.
     * 오류 종류만 남긴다.
     */
    private void retryLater(Job job, Failure failure) {
        tx.executeWithoutResult(status -> {
            if (!lockRunning(job.id())) {
                return;
            }
            Instant now = clock.instant();
            boolean exhausted = job.attempts() >= properties.maxAttempts();
            Duration wait = properties.retryBackoff().multipliedBy(1L << Math.min(job.attempts() - 1, 20));
            em.createNativeQuery("""
                            UPDATE embedding_job SET status = :status, last_error_code = :code,
                                                     next_attempt_at = :next, updated_at = :now
                            WHERE id = :id""")
                    .setParameter("status", exhausted ? "FAILED" : "PENDING")
                    .setParameter("code", failure.name())
                    .setParameter("next", Timestamp.from(exhausted ? now : now.plus(wait)))
                    .setParameter("now", Timestamp.from(now))
                    .setParameter("id", job.id())
                    .executeUpdate();
        });
    }

    private @Nullable Job loadJob(long jobId) {
        List<?> rows = tx.execute(status -> em.createNativeQuery("""
                        SELECT id, space_id, drive_item_id, document_id, attempts, source_hash, source_version
                        FROM embedding_job WHERE id = :id""")
                .setParameter("id", jobId)
                .getResultList());
        if (rows == null || rows.isEmpty()) {
            return null;
        }
        Object[] row = (Object[]) rows.getFirst();
        return new Job(((Number) row[0]).longValue(), ((Number) row[1]).longValue(), toLong(row[2]),
                toLong(row[3]), ((Number) row[4]).intValue(), (String) row[5],
                row[6] == null ? null : ((Number) row[6]).intValue());
    }

    private static @Nullable Long toLong(@Nullable Object value) {
        return value == null ? null : ((Number) value).longValue();
    }

    private String hash(String text) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest((fingerprint + text).getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private record Job(long id, long spaceId, @Nullable Long itemId, @Nullable Long documentId, int attempts,
            @Nullable String sourceHash, @Nullable Integer sourceVersion) {
    }
}
