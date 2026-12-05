package com.back.support;

import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.back.chat.application.EmbeddingReconcileJob;
import com.back.chat.application.EmbeddingWorker;
import com.jayway.jsonpath.JsonPath;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.ResultActions;

/**
 * 챗봇(S6) 테스트 베이스. 공통 픽스처(alice OWNER, bob이 S의 담당자, carol·dave 멤버, mallory 그룹 밖) 위에
 * 언어 모델 대역, 처리기 호출, 청크·할 일·대화 기록 확인과 직접 넣기 도우미를 둔다.
 * <p>
 * 테스트 설정에서는 처리기가 스스로 돌지 않는다({@code app.embedding.worker-enabled=false}). 반영은 {@link #drain()}으로 부른다.
 * 직접 넣는 청크의 벡터는 {@link FakeEmbeddingModel#vectorOf}로 만든다(같은 텍스트 → 같은 벡터, 단어가 겹칠수록 가까움).
 */
public abstract class ChatTestSupport extends HandoverTestSupport {

    @Autowired
    protected FakeChatModel chatModel;

    @Autowired
    protected FakeEmbeddingModel embeddingModel;

    @Autowired
    protected EmbeddingWorker worker;

    @Autowired
    protected EmbeddingReconcileJob reconcileJob;

    @BeforeEach
    void resetModels() {
        chatModel.reset();
        embeddingModel.reset();
    }

    // --- 경로 ---

    protected static String messages(long spaceId) {
        return "/api/v1/spaces/" + spaceId + "/chat/messages";
    }

    protected static String knowledge(long spaceId) {
        return "/api/v1/spaces/" + spaceId + "/chat/knowledge";
    }

    // --- 요청 ---

    protected ResultActions ask(String email, long spaceId, String question) throws Exception {
        return post(messages(spaceId), email, question == null ? "{}"
                : "{\"question\":" + DocumentJson.JSON.writeValueAsString(question) + "}");
    }

    /** 질문에 성공해야 한다(201). 응답 본문 */
    protected String askOk(String email, long spaceId, String question) throws Exception {
        return ask(email, spaceId, question).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
    }

    protected String askOk(String question) throws Exception {
        return askOk(BOB, s, question);
    }

    protected String historyBody(String email, long spaceId, String query) throws Exception {
        return get(messages(spaceId) + (query == null ? "" : "?" + query), email).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
    }

    // --- 처리기 ---

    /** 기한이 된 할 일을 모두 처리한다. 처리한 행 수 */
    protected int drain() {
        return worker.drain();
    }

    /** bob이 S에 파일을 올리고 반영까지 마친다. 항목 id */
    protected long uploadAndEmbed(String name, String content) throws Exception {
        long id = uploadOne(null, name, content);
        drain();
        return id;
    }

    // --- 할 일 ---

    protected Map<String, Object> jobOfItem(long itemId) {
        return jdbcTemplate.queryForMap("SELECT * FROM embedding_job WHERE drive_item_id = ?", itemId);
    }

    protected Map<String, Object> jobOfDocument(long documentId) {
        return jdbcTemplate.queryForMap("SELECT * FROM embedding_job WHERE document_id = ?", documentId);
    }

    protected String jobStatusOfItem(long itemId) {
        return (String) jobOfItem(itemId).get("status");
    }

    protected long jobsOfItem(long itemId) {
        return count("SELECT count(*) FROM embedding_job WHERE drive_item_id = ?", itemId);
    }

    protected long jobsOfSpace(long spaceId) {
        return count("SELECT count(*) FROM embedding_job WHERE space_id = ?", spaceId);
    }

    /** 처리 기한을 지금으로 당긴다(백오프를 기다리지 않고 다음 시도를 하게) */
    protected void makeDue(long jobId) {
        jdbcTemplate.update("UPDATE embedding_job SET next_attempt_at = ? WHERE id = ?",
                Timestamp.from(clock.instant()), jobId);
    }

    // --- 청크 ---

    protected long chunksOfItem(long itemId) {
        return count("SELECT count(*) FROM knowledge_chunk WHERE drive_item_id = ?", itemId);
    }

    protected long chunksOfSpace(long spaceId) {
        return count("SELECT count(*) FROM knowledge_chunk WHERE space_id = ?", spaceId);
    }

    protected long chunksOfDocument(long documentId) {
        return count("SELECT count(*) FROM knowledge_chunk WHERE document_id = ?", documentId);
    }

    /** 파일 청크 내용. 조각 순서대로 */
    protected List<String> chunkTextsOfItem(long itemId) {
        return jdbcTemplate.queryForList(
                "SELECT content FROM knowledge_chunk WHERE drive_item_id = ? ORDER BY chunk_index", String.class,
                itemId);
    }

    /** 모듈 청크 내용. 조각 순서대로 */
    protected List<String> chunkTextsOfModule(long documentId, String moduleId) {
        return jdbcTemplate.queryForList("""
                SELECT content FROM knowledge_chunk WHERE document_id = ? AND module_id = ?::uuid
                ORDER BY chunk_index""", String.class, documentId, moduleId);
    }

    /** 문서 청크의 (모듈 id → 청크 행 id 목록). 교체 여부를 행 id로 확인한다 */
    protected List<Map<String, Object>> chunkRowsOfDocument(long documentId) {
        return jdbcTemplate.queryForList("""
                SELECT id, module_id::text AS module_id, chunk_index, content FROM knowledge_chunk
                WHERE document_id = ? ORDER BY module_id, chunk_index""", documentId);
    }

    /** 파일 청크를 바로 넣는다. 벡터는 대역이 그 내용에 줄 값이다 */
    protected long insertFileChunk(long spaceId, long itemId, int index, String content) {
        return jdbcTemplate.queryForObject("""
                        INSERT INTO knowledge_chunk (space_id, source_type, drive_item_id, chunk_index, content,
                                                     content_hash, embedding, created_at)
                        VALUES (?, 'FILE', ?, ?, ?, md5(?), ?::vector, ?)
                        RETURNING id""", Long.class, spaceId, itemId, index, content, content,
                embeddingModel.literalOf(content), Timestamp.from(clock.instant()));
    }

    /** 인수인계서 모듈 청크를 바로 넣는다 */
    protected long insertDocumentChunk(long spaceId, long documentId, String moduleId, int index, String content) {
        return jdbcTemplate.queryForObject("""
                        INSERT INTO knowledge_chunk (space_id, source_type, document_id, module_id, chunk_index,
                                                     content, content_hash, embedding, created_at)
                        VALUES (?, 'DOCUMENT', ?, ?::uuid, ?, ?, md5(?), ?::vector, ?)
                        RETURNING id""", Long.class, spaceId, documentId, moduleId, index, content, content,
                embeddingModel.literalOf(content), Timestamp.from(clock.instant()));
    }

    /** 파일의 할 일을 DONE으로 바로 넣는다 (직접 넣은 청크와 함께 쓴다) */
    protected void insertDoneJobOfItem(long spaceId, long itemId) {
        Timestamp now = Timestamp.from(clock.instant());
        jdbcTemplate.update("""
                INSERT INTO embedding_job (space_id, source_type, drive_item_id, status, attempts, next_attempt_at,
                                           created_at, updated_at)
                VALUES (?, 'FILE', ?, 'DONE', 1, ?, ?, ?)
                ON CONFLICT (drive_item_id) WHERE drive_item_id IS NOT NULL
                DO UPDATE SET status = 'DONE'""", spaceId, itemId, now, now, now);
    }

    /** 자유 기록 모듈 항목 */
    protected static tools.jackson.databind.node.ObjectNode freeNote(String title, String content) {
        return DocumentJson.data("title", title, "kind", "TIP", "content", content);
    }

    /** bob이 S에 빈 문서를 만들고 자유 기록 모듈을 덧붙여 저장한다. 저장 결과 */
    protected DocumentJson draftWithNote(String title, String content) throws Exception {
        DocumentJson doc = blankDocument();
        doc.add("FREE_NOTE", freeNote(title, content));
        return saveOk(doc);
    }

    protected static String newModuleId() {
        return UUID.randomUUID().toString();
    }

    // --- 대화 기록 ---

    /** 대화 기록을 바로 넣는다. {@code resetAt}이 있으면 리셋된 기록이다. 행 id */
    protected long insertMessage(long spaceId, long userId, String question, String answer, Instant createdAt,
            Instant resetAt) {
        return jdbcTemplate.queryForObject("""
                        INSERT INTO chat_message (space_id, user_id, question, answer, sources, created_at, updated_at,
                                                  created_by, updated_by, deleted_at)
                        VALUES (?, ?, ?, ?, '[]'::jsonb, ?, ?, ?, ?, ?)
                        RETURNING id""", Long.class, spaceId, userId, question, answer,
                Timestamp.from(createdAt), Timestamp.from(createdAt), userId, userId,
                resetAt == null ? null : Timestamp.from(resetAt));
    }

    protected long insertMessage(long spaceId, long userId, String question, String answer) {
        return insertMessage(spaceId, userId, question, answer, clock.instant(), null);
    }

    protected long messagesOf(long spaceId, long userId) {
        return count("SELECT count(*) FROM chat_message WHERE space_id = ? AND user_id = ?", spaceId, userId);
    }

    protected long liveMessagesOf(long spaceId, long userId) {
        return count("SELECT count(*) FROM chat_message WHERE space_id = ? AND user_id = ? AND deleted_at IS NULL",
                spaceId, userId);
    }

    protected long resetMessagesOf(long spaceId, long userId) {
        return count(
                "SELECT count(*) FROM chat_message WHERE space_id = ? AND user_id = ? AND deleted_at IS NOT NULL",
                spaceId, userId);
    }

    protected long messagesOfSpace(long spaceId) {
        return count("SELECT count(*) FROM chat_message WHERE space_id = ?", spaceId);
    }

    // --- 응답 ---

    protected static <T> T read(String body, String path) {
        return JsonPath.read(body, path);
    }
}
