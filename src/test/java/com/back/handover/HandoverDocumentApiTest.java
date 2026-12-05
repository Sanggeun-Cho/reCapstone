package com.back.handover;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.back.space.api.SpaceDto;
import com.back.support.DocumentJson;
import com.back.support.HandoverDocumentTestSupport;
import com.back.support.ModuleExamples;
import com.jayway.jsonpath.JsonPath;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 작성 중 문서의 생성·조회·저장 (정책 9.1, 9.2). */
class HandoverDocumentApiTest extends HandoverDocumentTestSupport {

    private static final List<String> DEFAULT_TYPES = List.of("OVERVIEW", "ROUTINE_TASK", "ONGOING_WORK",
            "ACCOUNT_ACCESS", "CONTACT", "DOCUMENT_LOCATION", "CAUTION");

    @Test
    @DisplayName("DOC-01: 빈 문서 생성은 201. 제목 \"S 인수인계서\", 기본 모듈 7개 순서, 모든 항목 빈칸, version 0, schemaVersion 1, DRAFT, 작성자 bob")
    void createBlank() throws Exception {
        String body = createBlank(BOB, s).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();

        assertThat(JsonPath.<String>read(body, "$.title")).isEqualTo("S 인수인계서");
        assertThat(JsonPath.<List<String>>read(body, "$.modules[*].type")).containsExactlyElementsOf(DEFAULT_TYPES);
        List<Map<String, Object>> data = JsonPath.read(body, "$.modules[*].data");
        assertThat(data).allSatisfy(values -> assertThat(values.values()).as("모든 항목 빈칸").containsOnlyNulls());
        assertThat(JsonPath.<Integer>read(body, "$.version")).isZero();
        assertThat(JsonPath.<Integer>read(body, "$.schemaVersion")).isEqualTo(1);
        assertThat(JsonPath.<String>read(body, "$.status")).isEqualTo("DRAFT");
        assertThat(count("SELECT author_id FROM handover_document WHERE space_id = ?", s)).isEqualTo(bob);
    }

    @Test
    @DisplayName("DOC-02: 작성 중 문서가 있으면 다시 생성(BLANK / IMPORT)할 때 409 HANDOVER_DOCUMENT_ALREADY_EXISTS")
    void createTwice() throws Exception {
        blankDocument();

        createBlank(BOB, s).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("HANDOVER_DOCUMENT_ALREADY_EXISTS"));
        post(docs(s), BOB, "{\"source\":\"IMPORT\",\"sourceDocumentId\":1}").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("HANDOVER_DOCUMENT_ALREADY_EXISTS"));
    }

    @Test
    @DisplayName("DOC-03: 문서가 없으면 bob과 alice의 작성 중 문서 조회는 둘 다 404 HANDOVER_DOCUMENT_NOT_CREATED")
    void notCreated() throws Exception {
        for (String email : List.of(BOB, ALICE)) {
            get(current(s), email).andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value("HANDOVER_DOCUMENT_NOT_CREATED"))
                    .andExpect(jsonPath("$.detail").value("아직 인수인계서가 없습니다. 빈 문서로 시작하거나 이전 문서를 불러오세요."));
        }
    }

    @Test
    @DisplayName("DOC-04: 문서 생성은 alice 403 / dave 404 / mallory 404 / anon 401")
    void createAuthz() throws Exception {
        createBlank(ALICE, s).andExpect(status().isForbidden());
        createBlank(DAVE, s).andExpect(status().isNotFound());
        createBlank(MALLORY, s).andExpect(status().isNotFound());
        createBlank(ANON, s).andExpect(status().isUnauthorized());
        assertThat(count("SELECT count(*) FROM handover_document")).isZero();
    }

    @Test
    @DisplayName("DOC-05: 인계 진행 중 인수자 carol의 생성과 저장은 403 (담당자 아님)")
    void receiverCannotWrite() throws Exception {
        DocumentJson doc = blankDocument();
        handoverStatus.start(s, g, bob, carol);

        createBlank(CAROL, s).andExpect(status().isForbidden());
        save(CAROL, s, doc).andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("DOC-06: 작성 예시로 10종을 모두 채워 저장하면 200, version +1, 조회 결과가 보낸 값과 같다")
    void saveAllModules() throws Exception {
        DocumentJson doc = blankDocument();
        for (int i = 0; i < doc.size(); i++) {
            doc.replaceData(i, ModuleExamples.full(doc.type(i)));
        }
        for (String type : List.of("ASSET", "BUDGET", "FREE_NOTE")) {
            doc.add(type, ModuleExamples.full(type));
        }

        save(BOB, s, doc).andExpect(status().isOk()).andExpect(jsonPath("$.version").value(1));

        String body = currentBody(BOB, s);
        assertThat(JsonPath.<Integer>read(body, "$.version")).isEqualTo(1);
        assertThat(JsonPath.<List<String>>read(body, "$.modules[*].id")).containsExactlyElementsOf(doc.ids());
        for (int i = 0; i < doc.size(); i++) {
            Map<String, Object> saved = JsonPath.read(body, "$.modules[" + i + "].data");
            assertThat(saved).as(doc.type(i)).isEqualTo(DocumentJson.JSON.convertValue(doc.data(i), Map.class));
        }
    }

    @Test
    @DisplayName("DOC-07: 낡은 version으로 저장하면 409 HANDOVER_DOCUMENT_VERSION_CONFLICT, 내용·첨부·제외는 그대로")
    void staleVersion() throws Exception {
        driveFixture();
        DocumentJson doc = blankDocument();
        DocumentJson saved = saveOk(doc.copy().title("첫 저장").attach(1, f1).exclude(f2, "개인 메모"));
        long documentId = draftId(s);

        save(BOB, s, doc.title("낡은 저장").attach(2, f3)).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("HANDOVER_DOCUMENT_VERSION_CONFLICT"));

        assertThat(currentDocument().json()).isEqualTo(saved.json());
        assertThat(attachmentRows(documentId)).isEqualTo(1);
        assertThat(exclusionRows(documentId)).isEqualTo(1);
    }

    @Test
    @DisplayName("DOC-08: OWNER alice는 작성 중 문서를 조회할 수 있지만(200) 저장은 403")
    void ownerReadsOnly() throws Exception {
        DocumentJson doc = blankDocument();

        get(current(s), ALICE).andExpect(status().isOk());
        save(ALICE, s, doc).andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("DOC-09: dave와 mallory의 조회·저장은 404")
    void outsidersSeeNothing() throws Exception {
        DocumentJson doc = blankDocument();

        for (String email : List.of(DAVE, MALLORY)) {
            get(current(s), email).andExpect(status().isNotFound());
            save(email, s, doc).andExpect(status().isNotFound());
        }
    }

    @Test
    @DisplayName("DOC-10: 인계 진행 중이면 bob의 생성·저장·불러오기는 409 HANDOVER_IN_PROGRESS, 변화 없음")
    void lockedDuringHandover() throws Exception {
        DocumentJson doc = blankDocument();
        handoverStatus.start(s, g, bob, carol);

        createBlank(BOB, s).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("HANDOVER_IN_PROGRESS"));
        save(BOB, s, doc.title("바꾼 제목")).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("HANDOVER_IN_PROGRESS"));
        post(importUrl(s), BOB, "{\"version\":0,\"source\":\"BLANK\"}").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("HANDOVER_IN_PROGRESS"));

        String body = currentBody(BOB, s);
        assertThat(JsonPath.<Integer>read(body, "$.version")).isZero();
        assertThat(JsonPath.<String>read(body, "$.title")).isEqualTo("S 인수인계서");
    }

    @Test
    @DisplayName("DOC-11: 인계 진행 중 bob·alice의 목록·조회·시작 전 확인은 200, 인수자 carol은 403")
    void readsDuringHandover() throws Exception {
        blankDocument();
        handoverStatus.start(s, g, bob, carol);

        for (String url : List.of(docs(s), current(s), readiness(s))) {
            get(url, BOB).andExpect(status().isOk());
            get(url, ALICE).andExpect(status().isOk());
            get(url, CAROL).andExpect(status().isForbidden());
        }
    }

    @Test
    @DisplayName("DOC-12: 공백만 있는 값은 null로 저장된다")
    void blankBecomesNull() throws Exception {
        DocumentJson doc = blankDocument().set(0, "summary", "   ").set(0, "responsibilities", "주요 책임");

        saveOk(doc);

        String body = currentBody(BOB, s);
        assertThat(JsonPath.<Object>read(body, "$.modules[0].data.summary")).isNull();
        assertThat(JsonPath.<String>read(body, "$.modules[0].data.responsibilities")).isEqualTo("주요 책임");
        assertThat(count("SELECT count(*) FROM handover_document WHERE content::text LIKE '%   %'")).isZero();
    }

    @Test
    @DisplayName("DOC-13: 스페이스 이름을 바꿔도 문서 제목은 그대로다")
    void titleKeepsSpaceNameAtCreation() throws Exception {
        blankDocument();

        as(alice, () -> spaceService.rename(alice, s, new SpaceDto.NameReq("새 이름")));

        assertThat(JsonPath.<String>read(currentBody(BOB, s), "$.title")).isEqualTo("S 인수인계서");
    }

    @Test
    @DisplayName("DOC-14: 모듈 m1에 f1을 첨부한 뒤 m1을 뺀 본문으로 저장하면 m1의 첨부 행이 지워진다")
    void removedModuleLosesAttachments() throws Exception {
        driveFixture();
        DocumentJson doc = saveOk(blankDocument().attach(1, f1));
        String m1 = doc.id(1);

        saveOk(doc.remove(m1));

        assertThat(count("SELECT count(*) FROM handover_document_attachment WHERE module_id = ?::uuid", m1)).isZero();
    }

    @Test
    @DisplayName("DOC-15: 형식 위반 3건이면 400 INVALID_HANDOVER_DOCUMENT, errors 3건(path, reason, message), 변화 없음")
    void invalidDocument() throws Exception {
        DocumentJson doc = blankDocument().title("").set(1, "name", "가".repeat(101)).set(1, "cycle", "HOURLY");

        String body = save(BOB, s, doc).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_HANDOVER_DOCUMENT"))
                .andExpect(jsonPath("$.detail").value("입력한 내용 중 형식에 맞지 않는 항목이 있습니다. 표시된 항목을 고쳐 주세요."))
                .andReturn().getResponse().getContentAsString();

        List<Map<String, String>> errors = JsonPath.read(body, "$.errors");
        assertThat(errors).hasSize(3).allSatisfy(error -> {
            assertThat(error.get("path")).isNotBlank();
            assertThat(error.get("reason")).isNotBlank();
            assertThat(error.get("message")).isNotBlank();
        });
        assertThat(errors).extracting(error -> error.get("path"))
                .containsExactlyInAnyOrder("title", "modules[1].data.name", "modules[1].data.cycle");
        assertThat(JsonPath.<Integer>read(currentBody(BOB, s), "$.version")).isZero();
    }

    @Test
    @DisplayName("DOC-16: 인수자 carol의 작성 중 문서 조회는 403. 응답에 문서 내용이 없고 detail은 사용자 문구다")
    void receiverGetsNoContent() throws Exception {
        blankDocument();
        handoverStatus.start(s, g, bob, carol);

        String body = get(current(s), CAROL).andExpect(status().isForbidden())
                .andReturn().getResponse().getContentAsString();

        assertThat(body).doesNotContain("modules").doesNotContain("S 인수인계서");
        String detail = JsonPath.read(body, "$.detail");
        assertThat(detail).isNotBlank().doesNotContain("ACCESS_DENIED").doesNotContain("Exception");
    }

    @Test
    @DisplayName("DOC-17: 문서가 없을 때 시작 전 확인은 200, ready=false, documentMissing=true")
    void readinessWithoutDocument() throws Exception {
        get(readiness(s), BOB).andExpect(status().isOk())
                .andExpect(jsonPath("$.ready").value(false))
                .andExpect(jsonPath("$.blocking.documentMissing").value(true));
    }

    @Test
    @DisplayName("DEL-10: 확인 없이 내용 있는 모듈을 빼면 응답은 code MODULE_DELETE_UNCONFIRMED, 사용자 문구 detail, modules 배열")
    void deletionResponse() throws Exception {
        DocumentJson doc = saveOk(blankDocument().set(1, "name", "월 매출 정산 보고"));

        save(BOB, s, doc.remove(doc.id(1))).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("MODULE_DELETE_UNCONFIRMED"))
                .andExpect(jsonPath("$.detail").value("내용이 있는 모듈이 삭제됩니다. 삭제한 내용은 되돌릴 수 없습니다. 계속하려면 확인해 주세요."))
                .andExpect(jsonPath("$.modules").isArray())
                .andExpect(jsonPath("$.modules[0].title").value("월 매출 정산 보고"));
    }
}
