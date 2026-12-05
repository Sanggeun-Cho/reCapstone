package com.back.handover;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.back.support.DocumentJson;
import com.back.support.HandoverDocumentTestSupport;
import com.back.support.ModuleExamples;
import com.jayway.jsonpath.JsonPath;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 불러오기·초기화 (정책 9.1 제2항~제4항, 9.2 제8항).
 * <p>
 * 고정 문서 d1: 제목 "이전 문서", 모듈 5개(업무 개요, 정기 업무, 진행 중인 일, 계정·접근 권한, 연락처, 모두 작성 예시로 채움),
 * 정기 업무(modules[1])에 f1, 진행 중인 일(modules[2])에 폴더 F 첨부, 최상위 파일 memo.txt 제외. 인계 완료로 고정한다.
 */
class DocumentImportApiTest extends HandoverDocumentTestSupport {

    private long memo;
    private long d1;
    private DocumentJson d1Content;

    @BeforeEach
    void setUpFrozenDocument() throws Exception {
        driveFixture();
        memo = uploadOne(null, "memo.txt", "memo");
        DocumentJson doc = blankDocument().title("이전 문서");
        for (String id : List.of(doc.id(5), doc.id(6))) {
            doc.remove(id);
        }
        for (int i = 0; i < doc.size(); i++) {
            doc.replaceData(i, ModuleExamples.full(doc.type(i)));
        }
        d1Content = saveOk(doc.attach(1, f1).attach(2, folderF).exclude(memo, "개인 메모"));
        d1 = freezeCompleted(s);
    }

    private String importRequest(long version, String source, Long sourceId, String... confirm) {
        StringBuilder body = new StringBuilder("{\"version\":" + version + ",\"source\":\"" + source + "\"");
        if (sourceId != null) {
            body.append(",\"sourceDocumentId\":").append(sourceId);
        }
        if (confirm.length > 0) {
            body.append(",\"confirmDeletedModuleIds\":[\"").append(String.join("\",\"", confirm)).append("\"]");
        }
        return body.append('}').toString();
    }

    /** 작성 중 문서: 업무 개요·정기 업무에 내용, 정기 업무에 f3 첨부, memo.txt 제외, 제목 "내 문서" */
    private DocumentJson draftWithContent() throws Exception {
        return saveOk(blankDocument().title("내 문서")
                .set(0, "summary", "지금 쓰는 개요").set(1, "name", "지금 쓰는 업무").attach(1, f3)
                .exclude(memo, "지금 쓰는 제외"));
    }

    private void assertSameModulesAsD1(String body) {
        assertThat(JsonPath.<List<String>>read(body, "$.modules[*].type"))
                .containsExactly("OVERVIEW", "ROUTINE_TASK", "ONGOING_WORK", "ACCOUNT_ACCESS", "CONTACT");
        for (int i = 0; i < d1Content.size(); i++) {
            Map<String, Object> data = JsonPath.read(body, "$.modules[" + i + "].data");
            assertThat(data).isEqualTo(DocumentJson.JSON.convertValue(d1Content.data(i), Map.class));
        }
        assertThat(JsonPath.<List<String>>read(body, "$.modules[*].id")).as("모듈 id는 새로 발급")
                .doesNotContainAnyElementsOf(d1Content.ids());
    }

    @Test
    @DisplayName("IMP-01: 작성 중 문서가 없을 때 d1을 불러와 생성하면 201. 모듈 내용 같음, id 새로 발급, f1·F 첨부 복사, 제외 없음, 기본 제목")
    void createFromFrozen() throws Exception {
        String body = post(docs(s), BOB, "{\"source\":\"IMPORT\",\"sourceDocumentId\":" + d1 + "}")
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();

        assertSameModulesAsD1(body);
        assertThat(JsonPath.<List<Number>>read(body, "$.modules[1].attachments[*].itemId"))
                .extracting(Number::longValue).containsExactly(f1);
        assertThat(JsonPath.<List<Number>>read(body, "$.modules[2].attachments[*].itemId"))
                .extracting(Number::longValue).containsExactly(folderF);
        assertThat(JsonPath.<List<Object>>read(body, "$.exclusions")).isEmpty();
        assertThat(JsonPath.<String>read(body, "$.title")).isEqualTo("S 인수인계서");
    }

    @Test
    @DisplayName("IMP-02: d1을 고정한 뒤 f1을 휴지통에 넣고 F를 영구 삭제하면, 불러올 때 f1·F 첨부는 복사되지 않고 나머지는 복사된다")
    void skipsTrashedAndPurged() throws Exception {
        trash(f1);
        trash(folderF);
        purge(folderF);

        String body = post(docs(s), BOB, "{\"source\":\"IMPORT\",\"sourceDocumentId\":" + d1 + "}")
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();

        assertSameModulesAsD1(body);
        assertThat(JsonPath.<List<Object>>read(body, "$.modules[*].attachments[*]")).isEmpty();
    }

    @Test
    @DisplayName("IMP-03: 작성 중 문서에 d1을 불러오면(내용 있는 모듈 모두 확인) 200. 모듈·첨부·제외가 d1 기준으로 바뀌고 제목은 유지, version +1")
    void importIntoDraft() throws Exception {
        DocumentJson draft = draftWithContent();

        String body = post(importUrl(s), BOB, importRequest(draft.version(), "IMPORT", d1, draft.id(0), draft.id(1)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();

        assertSameModulesAsD1(body);
        assertThat(JsonPath.<List<Number>>read(body, "$.modules[*].attachments[*].itemId"))
                .extracting(Number::longValue).containsExactly(f1, folderF);
        assertThat(JsonPath.<List<Object>>read(body, "$.exclusions")).isEmpty();
        assertThat(JsonPath.<String>read(body, "$.title")).isEqualTo("내 문서");
        assertThat(JsonPath.<Integer>read(body, "$.version").longValue()).isEqualTo(draft.version() + 1);
        assertThat(exclusionRows(draftId(s))).isZero();
    }

    @Test
    @DisplayName("IMP-04: 낡은 version으로 불러오면 409 HANDOVER_DOCUMENT_VERSION_CONFLICT")
    void staleVersion() throws Exception {
        DocumentJson draft = draftWithContent();

        post(importUrl(s), BOB, importRequest(draft.version() - 1, "IMPORT", d1, draft.id(0), draft.id(1)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("HANDOVER_DOCUMENT_VERSION_CONFLICT"));
    }

    @Test
    @DisplayName("IMP-05: 불러올 대상이 작성 중 문서·다른 스페이스의 고정 문서·없는 id이면 404 HANDOVER_DOCUMENT_NOT_FOUND")
    void invalidSource() throws Exception {
        long other = otherSpaceOfBob();
        createBlank(BOB, other).andExpect(status().isCreated());
        long foreignFrozen = freezeCompleted(other);
        DocumentJson draft = blankDocument();
        long draftId = draftId(s);

        for (long source : List.of(draftId, foreignFrozen, 999_999L)) {
            post(importUrl(s), BOB, importRequest(draft.version(), "IMPORT", source))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value("HANDOVER_DOCUMENT_NOT_FOUND"));
        }
    }

    @Test
    @DisplayName("IMP-06: 고정 문서가 여러 개면 목록의 frozen은 최신순이다")
    void frozenNewestFirst() throws Exception {
        clock.advance(Duration.ofDays(1));
        createBlank(BOB, s).andExpect(status().isCreated());
        long d2 = freezeCompleted(s);

        String body = get(docs(s), BOB).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();

        assertThat(JsonPath.<List<Number>>read(body, "$.frozen[*].id")).extracting(Number::longValue)
                .containsExactly(d2, d1);
        assertThat(JsonPath.<Object>read(body, "$.current")).isNull();
    }

    @Test
    @DisplayName("IMP-07: 인계 진행 중 불러오기는 409 HANDOVER_IN_PROGRESS")
    void importLocked() throws Exception {
        DocumentJson draft = blankDocument();
        handoverStatus.start(s, g, bob, carol);

        post(importUrl(s), BOB, importRequest(draft.version(), "IMPORT", d1)).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("HANDOVER_IN_PROGRESS"));
    }

    @Test
    @DisplayName("IMP-08: IMP-03 전제에서 확인 없이 불러오면 409 MODULE_DELETE_UNCONFIRMED, modules에 내용 있는 모듈 전부, 문서 변화 없음")
    void importNeedsConfirmation() throws Exception {
        DocumentJson draft = draftWithContent();

        post(importUrl(s), BOB, importRequest(draft.version(), "IMPORT", d1)).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("MODULE_DELETE_UNCONFIRMED"))
                .andExpect(jsonPath("$.modules[*].id").value(
                        org.hamcrest.Matchers.containsInAnyOrder(draft.id(0), draft.id(1))));

        assertThat(currentDocument().json()).isEqualTo(draft.json());
    }

    @Test
    @DisplayName("IMP-09: 내용 있는 모듈 3개를 확인하고 초기화(BLANK)하면 200. 기본 모듈 7개(새 id, 빈칸), 첨부·제외 없음, 제목 유지, version +1")
    void resetToBlank() throws Exception {
        DocumentJson draft = saveOk(draftWithContent().set(2, "title", "진행 중인 일"));

        String body = post(importUrl(s), BOB,
                importRequest(draft.version(), "BLANK", null, draft.id(0), draft.id(1), draft.id(2)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();

        assertThat(JsonPath.<List<String>>read(body, "$.modules[*].type")).containsExactly("OVERVIEW", "ROUTINE_TASK",
                "ONGOING_WORK", "ACCOUNT_ACCESS", "CONTACT", "DOCUMENT_LOCATION", "CAUTION");
        assertThat(JsonPath.<List<String>>read(body, "$.modules[*].id")).doesNotContainAnyElementsOf(draft.ids());
        List<Map<String, Object>> data = JsonPath.read(body, "$.modules[*].data");
        assertThat(data).allSatisfy(values -> assertThat(values.values()).containsOnlyNulls());
        assertThat(JsonPath.<List<Object>>read(body, "$.modules[*].attachments[*]")).isEmpty();
        assertThat(JsonPath.<List<Object>>read(body, "$.exclusions")).isEmpty();
        assertThat(JsonPath.<String>read(body, "$.title")).isEqualTo("내 문서");
        assertThat(JsonPath.<Integer>read(body, "$.version").longValue()).isEqualTo(draft.version() + 1);
    }

    @Test
    @DisplayName("IMP-10: 작성 중 문서의 모듈이 모두 빈 모듈이면 확인 없이 초기화할 수 있다 (200)")
    void resetEmptyDraft() throws Exception {
        DocumentJson draft = blankDocument();

        post(importUrl(s), BOB, importRequest(draft.version(), "BLANK", null)).andExpect(status().isOk());
    }

    @Test
    @DisplayName("IMP-11: {source: IMPORT}에 대상이 없거나 {source: BLANK}에 대상이 있으면 400 INVALID_INPUT")
    void sourceMismatch() throws Exception {
        post(docs(s), BOB, "{\"source\":\"IMPORT\"}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
        post(docs(s), BOB, "{\"source\":\"BLANK\",\"sourceDocumentId\":" + d1 + "}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT"));

        DocumentJson draft = blankDocument();
        post(importUrl(s), BOB, importRequest(draft.version(), "IMPORT", null)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
        post(importUrl(s), BOB, importRequest(draft.version(), "BLANK", d1)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
    }

    @Test
    @DisplayName("IMP-12: 인계 진행 중 초기화는 409 HANDOVER_IN_PROGRESS")
    void resetLocked() throws Exception {
        DocumentJson draft = blankDocument();
        handoverStatus.start(s, g, bob, carol);

        post(importUrl(s), BOB, importRequest(draft.version(), "BLANK", null)).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("HANDOVER_IN_PROGRESS"));
    }
}
