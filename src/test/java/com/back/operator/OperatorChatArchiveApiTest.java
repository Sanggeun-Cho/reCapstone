package com.back.operator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.back.support.DocumentJson;
import com.back.support.OperatorQueryTestSupport;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 운영자의 지워진 대화 기록 조회 L11 (TEST_SPEC 10장 운영 조회 OPS-94~97, 정책 10.6, 6.3 제3항).
 *
 * <p>공통 전제: bob이 S에서 질문 2개(1번 출처 파일 f1, 2번 출처 bob의 작성 중 문서 모듈 m1) → 시각 T에 긴급 재지정으로 carol 담당 →
 * carol이 질문 1개. 대화 기록은 질문 API 대신 저장 형식 그대로 넣는다(모델·검색을 거치지 않고 출처를 정하기 위해).
 */
class OperatorChatArchiveApiTest extends OperatorQueryTestSupport {

    private static final Duration ARCHIVE = Duration.ofDays(90);

    private long fileMessage;
    private long documentMessage;
    private long bobDocument;
    private String moduleId;
    private String documentTitle;
    private Instant t;

    @BeforeEach
    void archiveOfBob() throws Exception {
        session(OP1);
        driveFixture();
        DocumentJson doc = blankDocument();
        bobDocument = draftId(s);
        moduleId = doc.id(0);
        documentTitle = jdbcTemplate.queryForObject("SELECT title FROM handover_document WHERE id = ?",
                String.class, bobDocument);

        fileMessage = insertMessage(s, bob, "질문 1", "답변 1");
        setSources(fileMessage, "[{\"type\":\"FILE\",\"itemId\":" + f1 + "}]");
        tick();
        documentMessage = insertMessage(s, bob, "질문 2", "답변 2");
        setSources(documentMessage,
                "[{\"type\":\"DOCUMENT\",\"documentId\":" + bobDocument + ",\"moduleId\":\"" + moduleId + "\"}]");
        tick();

        t = clock.instant();
        forceReassign(s, carol);
        insertMessage(s, carol, "carol 질문", "carol 답변");
    }

    private void setSources(long messageId, String json) {
        jdbcTemplate.update("UPDATE chat_message SET sources = ?::jsonb WHERE id = ?", json, messageId);
    }

    private String archives(String query) throws Exception {
        return opBody("/spaces/" + s + "/chat-archives" + query);
    }

    private Map<String, Object> rowOf(String body, long messageId) {
        return rows(body, "$.content[?(@.id == " + messageId + ")]").getFirst();
    }

    @Test
    @DisplayName("OPS-94: 지워진 대화 기록만 질문 최근 순으로 보이고 출처는 파일 이름, 문서 제목과 모듈 id로 풀린다")
    void archivedMessages() throws Exception {
        // 근거: 정책 10.6 제1항, 6.3 제3항
        // given: 공통 전제(@BeforeEach)의 긴급 재지정
        assertThat(resetMessagesOf(s, bob)).as("전제: 긴급 재지정으로 bob의 기록이 지워졌다").isEqualTo(2);

        // when
        String body = archives("");
        // then
        assertThat(ids(body, "$.content[*].id")).containsExactly(documentMessage, fileMessage);
        assertThat(longAt(body, "$.content[0].user.id")).isEqualTo(bob);
        assertThat((String) at(body, "$.content[0].question")).isEqualTo("질문 2");
        assertThat((String) at(body, "$.content[0].answer")).isEqualTo("답변 2");
        assertThat((Object) at(body, "$.content[0].askedAt")).isNotNull();
        assertThat(Instant.parse(at(body, "$.content[0].resetAt"))).isEqualTo(t);

        List<Map<String, Object>> documentSources = rows(body, "$.content[0].sources");
        assertThat(documentSources).singleElement().satisfies(source -> assertThat(source)
                .containsEntry("type", "DOCUMENT").containsEntry("documentId", (int) bobDocument)
                .containsEntry("title", documentTitle).containsEntry("moduleId", moduleId));
        List<Map<String, Object>> fileSources = rows(body, "$.content[1].sources");
        assertThat(fileSources).singleElement().satisfies(source -> assertThat(source)
                .containsEntry("type", "FILE").containsEntry("itemId", (int) f1).containsEntry("name", "f1.txt"));
    }

    @Test
    @DisplayName("OPS-94a: 파일이 영구 삭제되면 이름이 없고, 문서가 최근 고정 문서가 아니게 되어도 문서 출처는 그대로 풀린다")
    void sourcesOutsideCurrentScope() throws Exception {
        // 근거: 정책 10.6 제1항, 6.3 제3항
        // given: 파일 영구 삭제, 문서가 최근 고정 문서가 아니게 됨
        as(carol, () -> fileService.trash(carol, s, f1));
        as(carol, () -> {
            trashService.purge(carol, s, f1);
            return null;
        });
        // carol이 문서를 만들어 두어야 dave로 재지정할 때 carol 문서가 가장 최근 고정 문서가 된다
        createBlank(CAROL, s).andExpect(status().isCreated());
        forceReassign(s, dave);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT count(*) FROM handover_document WHERE space_id = ? AND frozen_at IS NOT NULL", Long.class, s))
                .as("전제: bob 문서 말고 carol 문서도 고정됐다").isEqualTo(2);

        // when
        String body = archives("?userId=" + bob);
        // then
        Map<String, Object> file = ((List<Map<String, Object>>) rowOf(body, fileMessage).get("sources")).getFirst();
        assertThat(file).containsEntry("type", "FILE").containsEntry("itemId", (int) f1);
        assertThat(file.get("name")).isNull();
        Map<String, Object> document =
                ((List<Map<String, Object>>) rowOf(body, documentMessage).get("sources")).getFirst();
        assertThat(document).containsEntry("documentId", (int) bobDocument).containsEntry("title", documentTitle);
    }

    @Test
    @DisplayName("OPS-94b: 출처를 읽을 수 없는 과거 기록은 sources가 null이고 다른 행은 그대로다")
    void unreadableSources() throws Exception {
        // 근거: 정책 10.6 제1항, 6.3 제3항
        // given: 출처 JSON이 깨진 기록
        setSources(fileMessage, "{\"unexpected\": true}");

        // when
        String body = archives("");
        // then
        assertThat(rowOf(body, fileMessage)).containsEntry("sources", null).containsEntry("question", "질문 1");
        assertThat((List<?>) rowOf(body, documentMessage).get("sources")).hasSize(1);
    }

    @Test
    @DisplayName("OPS-95: userId로 거르고 없는 회원은 빈 목록, 숫자가 아니면 400")
    void filterByUser() throws Exception {
        // 근거: 정책 10.6 제1항, 6.3 제3항
        // when / then
        assertThat(ids(archives("?userId=" + carol), "$.content[*].id")).isEmpty();
        assertThat(ids(archives("?userId=" + bob), "$.content[*].id")).hasSize(2);
        assertThat(ids(archives("?userId=999999"), "$.content[*].id")).isEmpty();
        opGet("/spaces/" + s + "/chat-archives?userId=abc").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
    }

    @Test
    @DisplayName("OPS-96: 지워진 때부터 90일이 되기 1초 전까지 보이고 90일이면 정리 작업 전이어도 보이지 않는다")
    void ninetyDays() throws Exception {
        // 근거: 정책 10.6 제1항, 6.3 제3항
        // 다시 로그인하면 시계가 30초 가므로 그만큼 앞에서 멈춘다
        // given: 지워진 때로부터 90일 1초 전
        clock.advance(Duration.between(clock.instant(), t.plus(ARCHIVE).minusSeconds(31)));
        reloginOp1();
        assertThat(clock.instant()).as("전제: T + 90일 − 1초").isEqualTo(t.plus(ARCHIVE).minusSeconds(1));
        // when / then
        assertThat(ids(archives(""), "$.content[*].id")).hasSize(2);

        clock.advance(Duration.ofSeconds(1));
        assertThat(ids(archives(""), "$.content[*].id")).isEmpty();
        assertThat(resetMessagesOf(s, bob)).as("전제: 정리 작업은 돌지 않았다").isEqualTo(2);
    }

    @Test
    @DisplayName("OPS-97: 질문한 사람이 탈퇴해도, 그룹이 보관 중이어도 보인다")
    void withdrawnUserAndArchivedGroup() throws Exception {
        // 근거: 정책 6.3 제3항, 10.6 제1항
        // given: 질문한 사람이 탈퇴
        clock.advance(Duration.ofDays(1));
        withdraw(bob);

        // when / then
        String body = archives("");
        assertThat(ids(body, "$.content[*].id")).hasSize(2);
        assertThat((Boolean) at(body, "$.content[0].user.withdrawn")).isTrue();

        archiveG();
        assertThat(ids(archives(""), "$.content[*].id")).hasSize(2);
    }
}
