package com.back.chat;

import static org.assertj.core.api.Assertions.assertThat;

import com.back.auth.api.AuthDto;
import com.back.handover.domain.HandoverDocument;
import com.back.space.api.SpaceDto;
import com.back.space.application.SpaceDeletionService;
import com.back.support.ChatTestSupport;
import com.back.support.DocumentJson;
import java.sql.Timestamp;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * 1시간 정리 작업 (정책 6.2 제1항, DESIGN_REVIEW.md 6.13). 이벤트로 놓친 것을 메우고 참고 범위 밖 청크를 지운다.
 */
class EmbeddingReconcileTest extends ChatTestSupport {

    private static final AuthDto.ReauthReq REAUTH_REQ = new AuthDto.ReauthReq(PASSWORD, null);

    @Autowired
    SpaceDeletionService deletionService;

    @Test
    @DisplayName("RCN-01: 덮어쓰기로 생긴 휴지통 항목을 복구하면(할 일 행 없음) 정리 작업이 PENDING을 만들고, 처리 뒤 검색된다")
    void restoredPreviousVersionEmbedded() throws Exception {
        long f = uploadAndEmbed("a.txt", "예전판 고유표식 사과");
        upload(BOB, s, List.of(file("a.txt", "새판 바나나")), "onConflict=REPLACE");
        drain();
        long previous = jdbcTemplate.queryForObject(
                "SELECT id FROM drive_item WHERE space_id = ? AND trashed_at IS NOT NULL", Long.class, s);
        assertThat(previous).isNotEqualTo(f);
        restore(previous);
        assertThat(jobsOfItem(previous)).as("복구는 이벤트를 내지 않는다(S3 그대로)").isZero();

        reconcileJob.run();

        assertThat(jobStatusOfItem(previous)).isEqualTo("PENDING");
        drain();
        assertThat(jobStatusOfItem(previous)).isEqualTo("DONE");
        askOk("고유표식 사과");
        assertThat(chatModel.lastUser()).contains("예전판 고유표식");
    }

    @Test
    @DisplayName("RCN-02: 문서의 source_version이 현재 형식 버전보다 낮으면 PENDING → 다시 반영되어 현재 버전이 된다")
    void outdatedDocumentVersionReembedded() throws Exception {
        draftWithNote("메모", "메모 내용");
        long documentId = draftId(s);
        drain();
        jdbcTemplate.update("UPDATE embedding_job SET source_version = ? WHERE document_id = ?",
                HandoverDocument.SCHEMA_VERSION - 1, documentId);

        reconcileJob.run();

        assertThat(jobOfDocument(documentId).get("status")).isEqualTo("PENDING");
        drain();
        Map<String, Object> job = jobOfDocument(documentId);
        assertThat(job.get("status")).isEqualTo("DONE");
        assertThat(job.get("source_version")).isEqualTo(HandoverDocument.SCHEMA_VERSION);
    }

    @Test
    @DisplayName("RCN-02: 작성 중 문서와 최근 고정 문서에 할 일 행이 없으면 PENDING을 만든다")
    void missingDocumentJobCreated() throws Exception {
        draftWithNote("옛 메모", "옛 내용");
        long frozen = freezeCompleted(s);
        draftWithNote("새 메모", "새 내용");
        long draft = draftId(s);
        jdbcTemplate.update("DELETE FROM embedding_job");

        reconcileJob.run();

        assertThat(jobOfDocument(draft).get("status")).isEqualTo("PENDING");
        assertThat(jobOfDocument(frozen).get("status")).isEqualTo("PENDING");
    }

    @Test
    @DisplayName("RCN-03: 오래 RUNNING으로 멈춘 행은 PENDING으로 돌리고, 막 RUNNING이 된 행은 그대로 둔다")
    void staleRunningRequeued() throws Exception {
        long stale = uploadOne(null, "stale.txt", "멈춘 처리");
        long fresh = uploadOne(null, "fresh.txt", "진행 중 처리");
        Timestamp now = Timestamp.from(clock.instant());
        jdbcTemplate.update("UPDATE embedding_job SET status = 'RUNNING', updated_at = ? WHERE drive_item_id = ?",
                Timestamp.from(clock.instant().minus(Duration.ofHours(2))), stale);
        jdbcTemplate.update("UPDATE embedding_job SET status = 'RUNNING', updated_at = ? WHERE drive_item_id = ?",
                now, fresh);

        reconcileJob.run();

        assertThat(jobStatusOfItem(stale)).isEqualTo("PENDING");
        assertThat(jobStatusOfItem(fresh)).isEqualTo("RUNNING");
    }

    @Test
    @DisplayName("RCN-04: 최근이 아닌 고정 문서의 청크가 남아 있으면 지운다")
    void olderFrozenChunksDeleted() throws Exception {
        DocumentJson older = draftWithNote("옛 메모", "옛 내용");
        long olderId = freezeCompleted(s);
        draftWithNote("새 메모", "새 내용");
        long latestId = freezeCompleted(s);
        drain();
        insertDocumentChunk(s, olderId, older.id(older.size() - 1), 0, "[자유 기록] 옛 메모\n내용: 옛 내용");
        assertThat(chunksOfDocument(latestId)).isPositive();

        reconcileJob.run();

        assertThat(chunksOfDocument(olderId)).isZero();
        assertThat(chunksOfDocument(latestId)).isPositive();
    }

    @Test
    @DisplayName("RCN-05: 모두 정상이면 정리 작업을 두 번 돌려도 할 일과 청크가 바뀌지 않는다")
    void idempotent() throws Exception {
        uploadAndEmbed("a.txt", "정상 파일");
        draftWithNote("메모", "정상 문서");
        drain();
        List<Map<String, Object>> jobsBefore = jobs();
        List<Long> chunksBefore = allChunkIds();
        embeddingModel.clearCalls();

        reconcileJob.run();
        reconcileJob.run();
        drain();

        assertThat(jobs()).isEqualTo(jobsBefore);
        assertThat(allChunkIds()).isEqualTo(chunksBefore);
        assertThat(embeddingModel.calls()).isZero();
    }

    @Test
    @DisplayName("RCN-06: 휴지통에 있는 파일과 삭제된(보관 중) 스페이스의 파일에는 할 일 행을 만들지 않는다")
    void trashedAndArchivedIgnored() throws Exception {
        long trashed = uploadOne(null, "trashed.txt", "휴지통 파일");
        trash(trashed);
        long other = otherSpaceOfBob();
        long archived = uploadOne(other, null, "archived.txt", "보관 중 스페이스 파일".getBytes());
        as(alice, () -> deletionService.request(alice, other, new SpaceDto.DeletionReq(REAUTH_REQ)));
        as(bob, () -> {
            deletionService.approve(bob, other, new SpaceDto.DeletionReq(REAUTH_REQ));
            return null;
        });
        jdbcTemplate.update("DELETE FROM embedding_job");

        reconcileJob.run();

        assertThat(jobsOfItem(trashed)).isZero();
        assertThat(jobsOfItem(archived)).isZero();
    }

    private List<Map<String, Object>> jobs() {
        return jdbcTemplate.queryForList("SELECT * FROM embedding_job ORDER BY id");
    }

    private List<Long> allChunkIds() {
        return jdbcTemplate.queryForList("SELECT id FROM knowledge_chunk ORDER BY id", Long.class);
    }
}
