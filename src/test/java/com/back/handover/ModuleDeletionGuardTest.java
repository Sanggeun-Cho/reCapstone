package com.back.handover;

import static com.back.support.DocumentJson.data;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.back.handover.domain.DocumentModule;
import com.back.handover.domain.ModuleDeletionGuard;
import com.back.handover.domain.ModuleDeletionGuard.UnconfirmedModule;
import com.back.handover.domain.ModuleTextRenderer;
import com.back.handover.domain.ModuleType;
import com.back.support.DocumentJson;
import com.back.support.HandoverDocumentTestSupport;
import com.jayway.jsonpath.JsonPath;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 모듈 삭제 확인 (정책 9.2 제8항). 전제: m1(정기 업무, 항목 채움, f1 첨부), m2(진행 중인 일, 빈 모듈),
 * m3(계정·접근 권한, 항목은 비었고 f2만 첨부), m4(연락처, 항목 채움).
 */
class ModuleDeletionGuardTest extends HandoverDocumentTestSupport {

    private DocumentJson doc;
    private String m1;
    private String m2;
    private String m3;
    private String m4;
    private long documentId;

    @BeforeEach
    void setUpDocument() throws Exception {
        driveFixture();
        doc = saveOk(blankDocument()
                .set(1, "name", "월 매출 정산 보고").attach(1, f1)
                .attach(3, f2)
                .set(4, "name", "김담당 과장"));
        m1 = doc.id(1);
        m2 = doc.id(2);
        m3 = doc.id(3);
        m4 = doc.id(4);
        documentId = draftId(s);
    }

    @Test
    @DisplayName("DEL-01: m1을 뺀 본문을 확인 없이 저장하면 409 MODULE_DELETE_UNCONFIRMED, modules=[m1], 문서·첨부·version 그대로")
    void unconfirmed() throws Exception {
        String body = save(BOB, s, doc.copy().remove(m1)).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("MODULE_DELETE_UNCONFIRMED"))
                .andReturn().getResponse().getContentAsString();

        assertThat(JsonPath.<List<String>>read(body, "$.modules[*].id")).containsExactly(m1);
        assertThat(JsonPath.<String>read(body, "$.modules[0].type")).isEqualTo("ROUTINE_TASK");
        assertThat(JsonPath.<String>read(body, "$.modules[0].title")).isEqualTo("월 매출 정산 보고");
        assertThat(JsonPath.<Integer>read(body, "$.modules[0].contentLength")).isPositive();
        assertThat(JsonPath.<String>read(body, "$.modules[0].preview")).startsWith("[정기 업무] 월 매출 정산 보고");
        assertThat(currentDocument().json()).isEqualTo(doc.json());
        assertThat(attachmentRows(documentId)).isEqualTo(2);
    }

    @Test
    @DisplayName("DEL-02: 같은 본문에 confirmDeletedModuleIds=[m1]을 담으면 200, m1과 m1의 첨부 행이 지워지고 version +1")
    void confirmed() throws Exception {
        DocumentJson saved = saveOk(doc.copy().remove(m1).confirm(m1));

        assertThat(saved.ids()).doesNotContain(m1);
        assertThat(saved.version()).isEqualTo(doc.version() + 1);
        assertThat(count("SELECT count(*) FROM handover_document_attachment WHERE module_id = ?::uuid", m1)).isZero();
    }

    @Test
    @DisplayName("DEL-03: 빈 모듈 m2는 확인 없이 뺄 수 있다 (200)")
    void emptyModule() throws Exception {
        assertThat(saveOk(doc.copy().remove(m2)).ids()).doesNotContain(m2);
    }

    @Test
    @DisplayName("DEL-04: 항목이 비었고 첨부만 있는 m3은 확인 없이 뺄 수 있다 (200, 빈 모듈 기준은 9.4와 같음)")
    void attachmentOnlyModule() throws Exception {
        assertThat(saveOk(doc.copy().remove(m3)).ids()).doesNotContain(m3);
    }

    @Test
    @DisplayName("DEL-05: 내용 있는 m1·m4를 빼고 m1만 확인하면 409, modules=[m4]만")
    void partlyConfirmed() throws Exception {
        save(BOB, s, doc.copy().remove(m1).remove(m4).confirm(m1)).andExpect(status().isConflict())
                .andExpect(jsonPath("$.modules[*].id").value(org.hamcrest.Matchers.contains(m4)));
    }

    @Test
    @DisplayName("DEL-06: 확인 목록에 문서에 없는 id나 본문에 남은 모듈 id가 있으면 무시하고 200, 남은 모듈은 그대로")
    void ignoresIrrelevantIds() throws Exception {
        DocumentJson saved = saveOk(doc.copy().confirm(UUID.randomUUID().toString(), m4));

        assertThat(saved.ids()).containsExactlyElementsOf(doc.ids());
        assertThat(saved.data(4).get("name").asString()).isEqualTo("김담당 과장");
    }

    @Test
    @DisplayName("DEL-07: m1 삭제와 형식 위반이 함께 있으면 확인 없이도 400 INVALID_HANDOVER_DOCUMENT (형식 검증이 먼저)")
    void validationFirst() throws Exception {
        save(BOB, s, doc.copy().remove(m1).title("")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_HANDOVER_DOCUMENT"));
    }

    @Test
    @DisplayName("DEL-08: m1 삭제와 낡은 version이 함께 있으면 409 HANDOVER_DOCUMENT_VERSION_CONFLICT")
    void versionFirst() throws Exception {
        save(BOB, s, doc.copy().remove(m1).version(doc.version() - 1)).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("HANDOVER_DOCUMENT_VERSION_CONFLICT"));
    }

    @Test
    @DisplayName("DEL-09: 렌더링 텍스트가 300자인 모듈은 contentLength 300·preview 100자, 40자인 모듈은 contentLength 40·preview 전체")
    void describe() {
        DocumentModule long300 = noteWithLength(300);
        UnconfirmedModule longOne = ModuleDeletionGuard.describe(long300);
        assertThat(longOne.contentLength()).isEqualTo(300);
        assertThat(longOne.preview()).hasSize(100).isEqualTo(ModuleTextRenderer.render(long300).substring(0, 100));
        assertThat(longOne.title()).isEqualTo("제목");

        DocumentModule short40 = noteWithLength(40);
        UnconfirmedModule shortOne = ModuleDeletionGuard.describe(short40);
        assertThat(shortOne.contentLength()).isEqualTo(40);
        assertThat(shortOne.preview()).isEqualTo(ModuleTextRenderer.render(short40));
    }

    /** 렌더링 텍스트가 정확히 {@code length}자인 자유 기록 모듈 */
    private static DocumentModule noteWithLength(int length) {
        int base = ModuleTextRenderer.render(note("x")).length() - 1;
        return note("가".repeat(length - base));
    }

    private static DocumentModule note(String content) {
        return new DocumentModule(UUID.randomUUID(), ModuleType.FREE_NOTE, data("title", "제목", "content", content));
    }
}
