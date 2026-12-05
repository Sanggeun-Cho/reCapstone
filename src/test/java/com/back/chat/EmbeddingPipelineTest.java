package com.back.chat;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.back.chat.application.TextChunker;
import com.back.file.api.FileDto;
import com.back.file.event.FileUploaded;
import com.back.support.ChatTestSupport;
import com.back.support.DocumentJson;
import java.io.ByteArrayOutputStream;
import java.util.List;
import java.util.Map;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;

/**
 * 자료 반영 (정책 6.2, DESIGN_REVIEW.md 6.13). 아웃박스 할 일, 처리기, 바뀐 부분만 다시 임베딩, 긴 자료의 조각 나누기.
 * 처리기는 테스트에서 직접 부른다({@link #drain()}).
 */
class EmbeddingPipelineTest extends ChatTestSupport {

    @Autowired
    ApplicationEventPublisher publisher;

    @Test
    @DisplayName("KNW-01: txt 업로드 → 커밋과 함께 할 일 1행 PENDING → 처리 뒤 DONE, 청크 생성, source_hash 기록")
    void uploadCreatesJobAndChunks() throws Exception {
        long f = uploadOne(null, "guide.txt", "정산 보고는 매월 5일에 한다.");

        assertThat(jobsOfItem(f)).isOne();
        Map<String, Object> pending = jobOfItem(f);
        assertThat(pending.get("status")).isEqualTo("PENDING");
        assertThat(((Number) pending.get("attempts")).intValue()).isZero();
        assertThat(pending.get("space_id")).isEqualTo(s);

        drain();

        Map<String, Object> done = jobOfItem(f);
        assertThat(done.get("status")).isEqualTo("DONE");
        assertThat(done.get("source_hash")).isNotNull();
        assertThat(chunkTextsOfItem(f)).isNotEmpty().anySatisfy(text -> assertThat(text).contains("매월 5일"));
    }

    @Test
    @DisplayName("KNW-02: 업로드 트랜잭션이 커밋 때 롤백되면 할 일 행도 남지 않는다 (아웃박스)")
    void outboxRollsBackWithBusiness() throws Exception {
        // 커밋 직전(지연 제약 검사)에 실패시킨다. 할 일 행은 그 앞(BEFORE_COMMIT)에 쓰였으므로 함께 롤백되어야 한다
        jdbcTemplate.execute("""
                CREATE OR REPLACE FUNCTION test_fail_commit() RETURNS trigger LANGUAGE plpgsql AS $$
                BEGIN RAISE EXCEPTION 'injected commit failure'; END $$""");
        jdbcTemplate.execute("""
                CREATE CONSTRAINT TRIGGER test_fail_commit AFTER INSERT ON drive_item
                DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION test_fail_commit()""");
        try {
            upload(BOB, s, file("a.txt", "내용"));
        } finally {
            jdbcTemplate.execute("DROP TRIGGER test_fail_commit ON drive_item");
            jdbcTemplate.execute("DROP FUNCTION test_fail_commit()");
        }

        assertThat(count("SELECT count(*) FROM drive_item WHERE space_id = ? AND type = 'FILE'", s)).isZero();
        assertThat(count("SELECT count(*) FROM embedding_job")).isZero();
    }

    @Test
    @DisplayName("KNW-03: 처리기가 멈춘 채 커밋된 할 일은 처리기를 새로 시작해 폴링하면 처리된다")
    void pendingSurvivesRestart() throws Exception {
        long f = uploadOne(null, "a.txt", "재기동 뒤에도 남는 할 일");
        clock.advance(java.time.Duration.ofMinutes(10));
        assertThat(jobStatusOfItem(f)).as("처리기가 돌지 않으면 그대로 남는다").isEqualTo("PENDING");

        // 처리기는 메모리 상태 없이 테이블만 보고 일한다. 재기동한 처리기의 첫 폴링과 같다
        int processed = drain();

        assertThat(processed).isOne();
        assertThat(jobStatusOfItem(f)).isEqualTo("DONE");
        assertThat(chunksOfItem(f)).isPositive();
    }

    @Test
    @DisplayName("KNW-04: 같은 내용으로 덮어쓰면 DONE, 임베딩 호출 0회, 청크 그대로")
    void sameContentOverwriteSkipsEmbedding() throws Exception {
        long f = uploadAndEmbed("a.txt", "변하지 않는 내용");
        List<Long> before = chunkIds(f);
        embeddingModel.clearCalls();

        upload(BOB, s, List.of(file("a.txt", "변하지 않는 내용")), "onConflict=REPLACE")
                .andExpect(status().is2xxSuccessful());
        assertThat(jobStatusOfItem(f)).isEqualTo("PENDING");
        drain();

        assertThat(jobStatusOfItem(f)).isEqualTo("DONE");
        assertThat(embeddingModel.calls()).isZero();
        assertThat(chunkIds(f)).isEqualTo(before);
    }

    @Test
    @DisplayName("KNW-05: 다른 내용으로 덮어쓰면 그 파일의 청크가 새 내용으로 교체된다 (이전 청크 0개)")
    void changedContentReplacesChunks() throws Exception {
        long f = uploadAndEmbed("a.txt", "예전 내용 사과");
        List<Long> before = chunkIds(f);

        upload(BOB, s, List.of(file("a.txt", "새 내용 바나나")), "onConflict=REPLACE")
                .andExpect(status().is2xxSuccessful());
        drain();

        assertThat(chunkIds(f)).isNotEmpty().doesNotContainAnyElementsOf(before);
        assertThat(String.join("\n", chunkTextsOfItem(f))).contains("바나나").doesNotContain("사과");
        assertThat(jobOfItem(f).get("status")).isEqualTo("DONE");
    }

    @Test
    @DisplayName("KNW-06: 이름 변경 / 이동 / 휴지통 이동은 다시 임베딩하지 않는다 (임베딩 호출 0회, 청크 그대로)")
    void renameMoveTrashDoNotReembed() throws Exception {
        long folder = folder(null, "D");
        long f = uploadAndEmbed("a.txt", "이름과 위치가 바뀌어도 같은 내용");
        List<Long> before = chunkIds(f);
        embeddingModel.clearCalls();

        as(bob, () -> fileService.rename(bob, s, f, new FileDto.RenameReq("b.txt")));
        drain();
        move(f, folder);
        drain();
        trash(f);
        drain();

        assertThat(embeddingModel.calls()).isZero();
        assertThat(chunkIds(f)).isEqualTo(before);
        assertThat(jobStatusOfItem(f)).isEqualTo("DONE");
    }

    @Test
    @DisplayName("KNW-07: 휴지통에서 영구 삭제하면 청크와 할 일 행이 사라진다 (drive_item FK 전파)")
    void purgeRemovesChunksAndJob() throws Exception {
        long f = uploadAndEmbed("a.txt", "곧 지울 파일");
        assertThat(chunksOfItem(f)).isPositive();
        trash(f);

        purge(f);

        assertThat(chunksOfItem(f)).isZero();
        assertThat(jobsOfItem(f)).isZero();
    }

    @Test
    @DisplayName("KNW-08: png, hwp, zip은 UNSUPPORTED이고 임베딩 호출 0회")
    void unsupportedFormats() throws Exception {
        long png = uploadOne(s, null, "image.png", PNG);
        long hwp = uploadOne(s, null, "report.hwp", bytes(0xD0, 0xCF, 0x11, 0xE0, 0xA1, 0xB1, 0x1A, 0xE1, 0, 0, 0, 0));
        long zip = uploadOne(s, null, "bundle.zip", bytes('P', 'K', 3, 4, 20, 0, 0, 0, 8, 0, 0, 0, 0, 0, 0, 0));

        drain();

        assertThat(List.of(jobStatusOfItem(png), jobStatusOfItem(hwp), jobStatusOfItem(zip)))
                .containsOnly("UNSUPPORTED");
        assertThat(embeddingModel.calls()).isZero();
        assertThat(chunksOfSpace(s)).isZero();
    }

    @Test
    @DisplayName("KNW-09: 글자가 없는 PDF는 FAILED(EMPTY_TEXT)이고 다시 시도하지 않는다")
    void emptyPdfFailsWithoutRetry() throws Exception {
        long f = uploadOne(s, null, "scan.pdf", blankPdf());

        drain();
        Map<String, Object> job = jobOfItem(f);
        assertThat(job.get("status")).isEqualTo("FAILED");
        assertThat(job.get("last_error_code")).isEqualTo("EMPTY_TEXT");

        clock.advance(java.time.Duration.ofDays(1));
        makeDue(((Number) job.get("id")).longValue());
        drain();

        assertThat(jobOfItem(f).get("status")).isEqualTo("FAILED");
        assertThat(jobOfItem(f).get("attempts")).isEqualTo(job.get("attempts"));
        assertThat(embeddingModel.calls()).isZero();
    }

    @Test
    @DisplayName("KNW-10: 50만 자 텍스트도 전체가 여러 청크로 반영되고, 마지막 문단도 있으며, 이웃 청크가 chunk-overlap만큼 겹친다")
    void longTextFullyReflected() throws Exception {
        StringBuilder text = new StringBuilder();
        String[] words = {"정산", "보고서", "거래처", "마감", "확인", "결재", "세금계산서", "반품"};
        for (int i = 0; text.length() < 500_000; i++) {
            text.append(words[i % words.length]).append(' ').append(words[(i * 3 + 1) % words.length]).append("를 처리한다. ");
            if (i % 40 == 39) {
                text.append("\n\n");
            }
        }
        text.append("\n\n마지막문단고유문구 여기까지 반영되어야 한다.");
        String original = text.toString();

        long f = uploadOne(s, null, "long.txt", original.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        drain();

        assertThat(jobStatusOfItem(f)).isEqualTo("DONE");
        List<String> chunks = chunkTextsOfItem(f);
        assertThat(chunks).hasSizeGreaterThan(1);
        assertThat(chunks.getLast()).contains("마지막문단고유문구");
        StringBuilder rebuilt = new StringBuilder(chunks.getFirst());
        for (int i = 1; i < chunks.size(); i++) {
            int overlap = overlapOf(chunks.get(i - 1), chunks.get(i), 64);
            assertThat(overlap).as("청크 %d가 앞 청크의 끝 64토큰으로 시작한다", i).isPositive();
            rebuilt.append(chunks.get(i).substring(overlap));
        }
        for (String chunk : chunks) {
            assertThat(TextChunker.estimateTokens(chunk)).isLessThanOrEqualTo(512);
        }
        assertThat(rebuilt.toString().replaceAll("\\s", ""))
                .as("겹침을 빼고 이으면 원문 전체 (공백 제외)").isEqualTo(original.replaceAll("\\s", ""));
    }

    @Test
    @DisplayName("KNW-11: 모듈 10개를 반영한 뒤 모듈 1개만 고쳐 저장하면 임베딩 호출 1회, 그 모듈 청크만 교체된다")
    void onlyChangedModuleReembedded() throws Exception {
        DocumentJson doc = tenModules();
        long documentId = draftId(s);
        drain();
        assertThat(moduleIdsWithChunks(documentId)).hasSize(10);
        Map<String, List<Long>> before = chunkIdsByModule(documentId);
        embeddingModel.clearCalls();

        int edited = doc.size() - 1;
        doc.set(edited, "content", "고친 내용 새로운 문장");
        saveOk(doc);
        drain();

        assertThat(embeddingModel.calls()).isOne();
        Map<String, List<Long>> after = chunkIdsByModule(documentId);
        String editedId = doc.id(edited);
        assertThat(after.get(editedId)).isNotEmpty().doesNotContainAnyElementsOf(before.get(editedId));
        for (String moduleId : doc.ids()) {
            if (!moduleId.equals(editedId)) {
                assertThat(after.get(moduleId)).as("모듈 %s", moduleId).isEqualTo(before.get(moduleId));
            }
        }
        assertThat(String.join("\n", chunkTextsOfModule(documentId, editedId))).contains("고친 내용");
    }

    @Test
    @DisplayName("KNW-12: 모듈 하나를 지우고 저장하면 그 모듈 청크가 지워지고 임베딩 호출 0회")
    void removedModuleChunksDeleted() throws Exception {
        DocumentJson doc = tenModules();
        long documentId = draftId(s);
        drain();
        String removed = doc.id(doc.size() - 1);
        embeddingModel.clearCalls();

        saveOk(doc.remove(removed).confirm(removed));
        drain();

        assertThat(chunkTextsOfModule(documentId, removed)).isEmpty();
        assertThat(moduleIdsWithChunks(documentId)).hasSize(9);
        assertThat(embeddingModel.calls()).isZero();
    }

    @Test
    @DisplayName("KNW-13: 반영된 작성 중 문서가 인계 완료로 고정되면 임베딩 호출 0회, 청크의 출처 상태가 FROZEN, 이전 고정 문서의 청크 삭제")
    void freezeKeepsChunksAndDropsOlderFrozen() throws Exception {
        // 이전 고정 문서: bob이 쓰고 고정한 문서의 청크가 있다
        draftWithNote("예전 메모", "예전 고정 문서의 내용");
        long olderFrozen = freezeCompleted(s);
        drain();
        assertThat(chunksOfDocument(olderFrozen)).isPositive();

        long handoverId = startByBob();
        long draft = draftId(s);
        drain();
        List<Long> draftChunks = chunkIdsOfDocument(draft);
        assertThat(draftChunks).isNotEmpty();
        embeddingModel.clearCalls();

        signOk(BOB, handoverId);
        signOk(CAROL, handoverId);
        signOk(ALICE, handoverId);
        drain();

        assertThat(embeddingModel.calls()).isZero();
        assertThat(chunkIdsOfDocument(draft)).isEqualTo(draftChunks);
        assertThat(jdbcTemplate.queryForObject("""
                SELECT DISTINCT d.status FROM knowledge_chunk c JOIN handover_document d ON d.id = c.document_id
                WHERE c.document_id = ?""", String.class, draft)).isEqualTo("FROZEN");
        assertThat(chunksOfDocument(olderFrozen)).isZero();
    }

    @Test
    @DisplayName("KNW-14: 같은 트랜잭션에서 파일 3개 업로드 이벤트와 같은 파일의 덮어쓰기 이벤트가 와도 파일당 할 일 1행")
    void onePendingRowPerFileInTransaction() throws Exception {
        long f1 = uploadOne(null, "1.txt", "하나");
        long f2 = uploadOne(null, "2.txt", "둘");
        long f3 = uploadOne(null, "3.txt", "셋");
        jdbcTemplate.update("DELETE FROM embedding_job");

        transactionTemplate.executeWithoutResult(status -> {
            publisher.publishEvent(new FileUploaded(s, f1));
            publisher.publishEvent(new FileUploaded(s, f2));
            publisher.publishEvent(new FileUploaded(s, f3));
            publisher.publishEvent(new FileUploaded(s, f1));
        });

        assertThat(List.of(jobsOfItem(f1), jobsOfItem(f2), jobsOfItem(f3))).containsOnly(1L);
        assertThat(jobStatusOfItem(f1)).isEqualTo("PENDING");
    }

    @Test
    @DisplayName("KNW-15: 처리 중에 파일이 휴지통으로 가면 결과를 버리고 청크를 만들지 않는다")
    void trashedDuringProcessingIsDiscarded() throws Exception {
        long f = uploadOne(null, "a.txt", "처리 중에 휴지통으로 가는 파일");
        embeddingModel.beforeNextCall(() -> trash(f));

        drain();

        assertThat(chunksOfItem(f)).isZero();
        assertThat(item(f).getTrashedAt()).isNotNull();
    }

    @Test
    @DisplayName("KNW-16: chunk-tokens의 3배인 자유 기록 모듈은 같은 module_id의 청크 여럿이 되고 모두 머리말로 시작한다. 고치면 그 조각만 전부 교체")
    void longModuleSplitWithHeader() throws Exception {
        DocumentJson doc = draftWithNote("긴 메모", longHangul(512 * 3));
        long documentId = draftId(s);
        int note = doc.size() - 1;
        String noteId = doc.id(note);
        drain();

        List<String> pieces = chunkTextsOfModule(documentId, noteId);
        assertThat(pieces).hasSizeGreaterThan(1)
                .allSatisfy(piece -> assertThat(piece).startsWith("[자유 기록] 긴 메모"));
        Map<String, List<Long>> before = chunkIdsByModule(documentId);

        doc.set(note, "content", longHangul(512 * 3 + 10));
        saveOk(doc);
        drain();

        Map<String, List<Long>> after = chunkIdsByModule(documentId);
        assertThat(after.get(noteId)).hasSizeGreaterThan(1).doesNotContainAnyElementsOf(before.get(noteId));
        for (String moduleId : doc.ids()) {
            if (!moduleId.equals(noteId)) {
                assertThat(after.get(moduleId)).as("모듈 %s", moduleId).isEqualTo(before.get(moduleId));
            }
        }
    }

    @Test
    @DisplayName("KNW-18: 여러 조각으로 나뉜 모듈의 내용을 물으면 출처에 그 모듈이 한 번만 나온다")
    void splitModuleAppearsOnceInSources() throws Exception {
        DocumentJson doc = draftWithNote("긴 메모", longHangul(512 * 3));
        String noteId = doc.id(doc.size() - 1);
        drain();

        String body = askOk("긴 메모 내용 알려 줘");

        List<String> moduleIds = read(body, "$.sources[?(@.type == 'DOCUMENT')].moduleId");
        assertThat(moduleIds).containsOnlyOnce(noteId);
    }

    // --- 도우미 ---

    /** 기본 모듈 7개에 자유 기록 3개를 더해 모두 채운 문서를 저장한다. 저장 결과 */
    private DocumentJson tenModules() throws Exception {
        DocumentJson doc = blankDocument();
        for (int i = 0; i < doc.size(); i++) {
            doc.replaceData(i, com.back.support.ModuleExamples.full(doc.type(i)));
        }
        for (int i = 1; doc.size() < 10; i++) {
            doc.add("FREE_NOTE", freeNote("메모 " + i, "메모 내용 " + i));
        }
        return saveOk(doc);
    }

    private List<Long> chunkIds(long itemId) {
        return jdbcTemplate.queryForList("SELECT id FROM knowledge_chunk WHERE drive_item_id = ? ORDER BY id",
                Long.class, itemId);
    }

    private List<Long> chunkIdsOfDocument(long documentId) {
        return jdbcTemplate.queryForList("SELECT id FROM knowledge_chunk WHERE document_id = ? ORDER BY id",
                Long.class, documentId);
    }

    private List<String> moduleIdsWithChunks(long documentId) {
        return jdbcTemplate.queryForList(
                "SELECT DISTINCT module_id::text FROM knowledge_chunk WHERE document_id = ?", String.class, documentId);
    }

    private Map<String, List<Long>> chunkIdsByModule(long documentId) {
        Map<String, List<Long>> result = new java.util.HashMap<>();
        for (Map<String, Object> row : chunkRowsOfDocument(documentId)) {
            result.computeIfAbsent((String) row.get("module_id"), k -> new java.util.ArrayList<>())
                    .add(((Number) row.get("id")).longValue());
        }
        result.values().forEach(ids -> ids.sort(Long::compare));
        return result;
    }

    /** {@code next}가 {@code previous}의 끝 {@code tokens}토큰으로 시작하면 그 글자 수, 아니면 0 */
    private static int overlapOf(String previous, String next, int tokens) {
        for (int k = 1; k <= next.length(); k++) {
            String prefix = next.substring(0, k);
            int estimate = TextChunker.estimateTokens(prefix);
            if (estimate > tokens) {
                break;
            }
            if (estimate == tokens && previous.endsWith(prefix)) {
                return k;
            }
        }
        return 0;
    }

    /** 한글 {@code length}자. 띄어쓰기 없이 서로 다른 음절을 돌려 쓴다 */
    private static String longHangul(int length) {
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < length; i++) {
            text.append((char) ('가' + (i * 7) % 2000));
        }
        return text.toString();
    }

    private static byte[] blankPdf() throws Exception {
        try (PDDocument pdf = new PDDocument(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            pdf.addPage(new PDPage());
            pdf.save(out);
            return out.toByteArray();
        }
    }
}
