package com.back.handover;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.back.support.DocumentJson;
import com.back.support.HandoverDocumentTestSupport;
import com.jayway.jsonpath.JsonPath;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 제외 표시 (정책 9.3 제3항~제5항). */
class DocumentExclusionApiTest extends HandoverDocumentTestSupport {

    private DocumentJson doc;

    @BeforeEach
    void setUpDocument() throws Exception {
        driveFixture();
        doc = blankDocument();
    }

    private void assertInvalid(DocumentJson request, String reason) throws Exception {
        save(BOB, s, request).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_HANDOVER_DOCUMENT"))
                .andExpect(jsonPath("$.errors[0].path")
                        .value(reason.equals("EXCLUSION_NOT_FILE") ? "exclusions[0].itemId" : "exclusions[0].reason"))
                .andExpect(jsonPath("$.errors[0].reason").value(reason));
    }

    @Test
    @DisplayName("EXC-01: f1을 사유 \"개인 메모\"로 제외하면 저장되고 markedBy=bob, markedAt=현재 시각, f1은 누락이 아니다")
    void exclude() throws Exception {
        saveOk(doc.exclude(f1, "개인 메모"));

        String body = currentBody(BOB, s);
        assertThat(JsonPath.<Integer>read(body, "$.exclusions[0].itemId").longValue()).isEqualTo(f1);
        assertThat(JsonPath.<String>read(body, "$.exclusions[0].reason")).isEqualTo("개인 메모");
        assertThat(JsonPath.<String>read(body, "$.exclusions[0].name")).isEqualTo("f1.txt");
        assertThat(JsonPath.<String>read(body, "$.exclusions[0].path")).isEqualTo("/f1.txt");
        assertThat(JsonPath.<String>read(body, "$.exclusions[0].markedBy.name")).isEqualTo("밥");
        assertThat(JsonPath.<Boolean>read(body, "$.exclusions[0].markedBy.withdrawn")).isFalse();
        assertThat(Instant.parse(JsonPath.read(body, "$.exclusions[0].markedAt"))).isEqualTo(clock.instant());
        assertThat(unexplained(s)).doesNotContain(f1);
    }

    @Test
    @DisplayName("EXC-02: 사유가 빈칸·공백만이면 EXCLUSION_REASON_REQUIRED, 500자는 통과, 501자는 TOO_LONG")
    void reasonLength() throws Exception {
        assertInvalid(doc.copy().exclude(f1, ""), "EXCLUSION_REASON_REQUIRED");
        assertInvalid(doc.copy().exclude(f1, "   "), "EXCLUSION_REASON_REQUIRED");
        assertInvalid(doc.copy().exclude(f1, "가".repeat(501)), "TOO_LONG");
        saveOk(doc.copy().exclude(f1, "가".repeat(500)));
    }

    @Test
    @DisplayName("EXC-03: 폴더 F를 제외하면 400 EXCLUSION_NOT_FILE")
    void folderCannotBeExcluded() throws Exception {
        assertInvalid(doc.exclude(folderF, "폴더째 제외"), "EXCLUSION_NOT_FILE");
    }

    @Test
    @DisplayName("EXC-04: 같은 요청에서 f1을 첨부하고 제외하면 200, 제외는 없고 첨부만 있다")
    void attachmentWinsInSameRequest() throws Exception {
        DocumentJson saved = saveOk(doc.attach(1, f1).exclude(f1, "개인 메모"));

        assertThat(JsonPath.<List<Object>>read(currentBody(BOB, s), "$.exclusions")).isEmpty();
        assertThat(JsonPath.<List<Number>>read(currentBody(BOB, s), "$.modules[1].attachments[*].itemId"))
                .extracting(Number::longValue).containsExactly(f1);
        assertThat(saved.json()).isEqualTo(currentDocument().json());
    }

    @Test
    @DisplayName("EXC-05: F를 첨부한 상태에서 f2를 제외하면 200, 제외는 버려진다")
    void folderAttachmentWins() throws Exception {
        saveOk(doc.attach(1, folderF).exclude(f2, "개인 메모"));

        assertThat(JsonPath.<List<Object>>read(currentBody(BOB, s), "$.exclusions")).isEmpty();
    }

    @Test
    @DisplayName("EXC-06: f2를 제외한 뒤 F를 첨부하면 f2 제외가 사라지고, 다시 F 첨부를 빼도 제외는 돌아오지 않는다(f2 누락)")
    void exclusionDoesNotComeBack() throws Exception {
        DocumentJson excluded = saveOk(doc.exclude(f2, "개인 메모"));

        DocumentJson attached = saveOk(excluded.attach(1, folderF));
        assertThat(JsonPath.<List<Object>>read(currentBody(BOB, s), "$.exclusions")).isEmpty();

        saveOk(attached.clearAttachments(1));
        assertThat(JsonPath.<List<Object>>read(currentBody(BOB, s), "$.exclusions")).isEmpty();
        assertThat(unexplained(s)).contains(f2);
    }

    @Test
    @DisplayName("EXC-07: 같은 사유로 다시 저장하면 markedAt은 처음 시각(t1)을 유지하고, 사유를 바꾸면 그때 시각(t2)이 된다")
    void markedAtKeepsFirstTime() throws Exception {
        Instant t1 = clock.instant();
        DocumentJson saved = saveOk(doc.exclude(f1, "개인 메모"));

        clock.advance(Duration.ofHours(1));
        Instant t2 = clock.instant();
        saved = saveOk(saved);
        assertThat(Instant.parse(JsonPath.read(currentBody(BOB, s), "$.exclusions[0].markedAt"))).isEqualTo(t1);

        saveOk(saved.clearExclusions().exclude(f1, "업무와 무관한 개인 자료"));
        assertThat(Instant.parse(JsonPath.read(currentBody(BOB, s), "$.exclusions[0].markedAt"))).isEqualTo(t2);
    }

    @Test
    @DisplayName("EXC-08: 연결되지 않은 휴지통 항목 f1을 제외하면 400 ITEM_IN_TRASH")
    void trashedItem() throws Exception {
        trash(f1);

        save(BOB, s, doc.exclude(f1, "개인 메모")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("ITEM_IN_TRASH"));
    }

    @Test
    @DisplayName("EXC-09: 제외한 f1을 휴지통에 넣으면 제외 행은 남고 trashed=true·확인 대상 아님, 영구 삭제하면 제외 행이 사라진다")
    void excludedThenTrashed() throws Exception {
        saveOk(doc.exclude(f1, "개인 메모"));
        long documentId = draftId(s);

        trash(f1);
        assertThat(exclusionRows(documentId)).isEqualTo(1);
        assertThat(JsonPath.<Boolean>read(currentBody(BOB, s), "$.exclusions[0].trashed")).isTrue();
        assertThat(unexplained(s)).doesNotContain(f1);

        purge(f1);
        assertThat(exclusionRows(documentId)).isZero();
        assertThat(JsonPath.<List<Object>>read(currentBody(BOB, s), "$.exclusions")).isEmpty();
    }

    @Test
    @DisplayName("EXC-10: 다른 스페이스의 파일을 제외하면 404 ITEM_NOT_FOUND")
    void foreignFile() throws Exception {
        long other = otherSpaceOfBob();
        long foreign = uploadOne(other, null, "x.txt", "x".getBytes());

        save(BOB, s, doc.exclude(foreign, "개인 메모")).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("ITEM_NOT_FOUND"));
    }
}
