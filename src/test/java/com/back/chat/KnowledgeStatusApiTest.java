package com.back.chat;

import static org.assertj.core.api.Assertions.assertThat;

import com.back.support.ChatTestSupport;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * 자료 반영 상태 조회 (정책 6.2 제2항). 담당자만 본다.
 */
class KnowledgeStatusApiTest extends ChatTestSupport {

    @Test
    @DisplayName("KST-01: DONE 2, PENDING 1, FAILED 1, UNSUPPORTED 1이면 개수와 문제 파일 2개(이름, 경로, 상태, 오류 종류, 사용자 문구)")
    void countsAndProblems() throws Exception {
        long folderD = folder(null, "자료");
        uploadOne(null, "done1.txt", "반영된 파일 하나");
        uploadOne(null, "done2.txt", "반영된 파일 둘");
        long failed = uploadOne(s, folderD, "broken.pdf", PDF);
        long unsupported = uploadOne(s, null, "a.hwp", bytes(1, 2, 3, 4));
        drain();
        jdbcTemplate.update("""
                UPDATE embedding_job SET status = 'FAILED', attempts = 5, last_error_code = 'TEXT_EXTRACTION_FAILED'
                WHERE drive_item_id = ?""", failed);
        uploadOne(null, "pending.txt", "아직 처리 전");
        draftWithNote("메모", "메모 내용");
        long draft = draftId(s);
        drain();
        jdbcTemplate.update("UPDATE embedding_job SET status = 'PENDING' WHERE document_id = ?", draft);
        jdbcTemplate.update("UPDATE embedding_job SET status = 'PENDING' WHERE drive_item_id = "
                + "(SELECT id FROM drive_item WHERE name = 'pending.txt')");

        String body = get(knowledge(s), BOB).andReturn().getResponse().getContentAsString();

        Map<String, Object> files = read(body, "$.files");
        assertThat(files)
                .containsEntry("done", 2).containsEntry("pending", 1).containsEntry("failed", 1)
                .containsEntry("unsupported", 1);
        List<Map<String, Object>> problems = read(body, "$.problems");
        assertThat(problems).hasSize(2);
        Map<String, Object> failedRow = problems.stream()
                .filter(p -> ((Number) p.get("itemId")).longValue() == failed).findFirst().orElseThrow();
        assertThat(failedRow).containsEntry("name", "broken.pdf").containsEntry("path", "/자료/broken.pdf")
                .containsEntry("status", "FAILED").containsEntry("errorCode", "TEXT_EXTRACTION_FAILED")
                .containsEntry("message", "파일에서 글자를 읽지 못했습니다. 파일이 손상되지 않았는지 확인한 뒤 다시 올려 주세요.");
        Map<String, Object> unsupportedRow = problems.stream()
                .filter(p -> ((Number) p.get("itemId")).longValue() == unsupported).findFirst().orElseThrow();
        assertThat(unsupportedRow).containsEntry("name", "a.hwp").containsEntry("path", "/a.hwp")
                .containsEntry("status", "UNSUPPORTED").containsEntry("message", "챗봇이 읽을 수 없는 형식입니다.");
        List<Map<String, Object>> documents = read(body, "$.documents");
        assertThat(documents).hasSize(1);
        assertThat(((Number) documents.getFirst().get("documentId")).longValue()).isEqualTo(draft);
        assertThat(documents.getFirst()).containsEntry("state", "DRAFT").containsEntry("status", "PENDING");
    }

    @ParameterizedTest(name = "{0} → {1}")
    @CsvSource({"alice, 403", "carol, 403", "dave, 404", "bob, 200"})
    @DisplayName("KST-02: alice 403 / carol(인수자) 403 / dave 404 (bob 200)")
    void onlyAssignee(String user, int expected) throws Exception {
        handoverStatus.start(s, g, bob, carol);

        int actual = get(knowledge(s), ChatApiTest.email(user)).andReturn().getResponse().getStatus();

        assertThat(actual).isEqualTo(expected);
    }
}
