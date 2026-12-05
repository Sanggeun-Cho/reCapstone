package com.back.handover;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.back.support.DocumentJson;
import com.back.support.HandoverDocumentTestSupport;
import com.back.support.ModuleExamples;
import com.jayway.jsonpath.JsonPath;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 시작 전 확인 (정책 9.4). */
class HandoverReadinessTest extends HandoverDocumentTestSupport {

    /** 기본 모듈 7개의 모든 항목을 작성 예시로 채운다. */
    private DocumentJson filledDocument() throws Exception {
        DocumentJson doc = blankDocument();
        for (int i = 0; i < doc.size(); i++) {
            doc.replaceData(i, ModuleExamples.full(doc.type(i)));
        }
        return doc;
    }

    @Test
    @DisplayName("CHK-01: 빈 문서 직후(파일 없음)는 ready=false, emptyModules 7개, missingRequired에 OVERVIEW의 필수 3개 항목")
    void blankDocument_isNotReady() throws Exception {
        DocumentJson doc = blankDocument();

        String body = readinessBody(s);

        assertThat(JsonPath.<Boolean>read(body, "$.ready")).isFalse();
        assertThat(JsonPath.<List<String>>read(body, "$.blocking.emptyModules")).containsExactlyElementsOf(doc.ids());
        assertThat(JsonPath.<List<String>>read(body,
                "$.blocking.missingRequired[?(@.moduleId == '" + doc.id(0) + "')].field"))
                .containsExactlyInAnyOrder("summary", "responsibilities", "firstWeekTodo");
        assertThat(JsonPath.<List<String>>read(body, "$.blocking.missingRequired[?(@.moduleId == '" + doc.id(0) + "')].type"))
                .containsOnly("OVERVIEW");
    }

    @Test
    @DisplayName("CHK-02: 모든 모듈의 필수 항목을 채우고 파일이 없으면 ready=true (경고는 있어도 된다)")
    void filled_isReady() throws Exception {
        saveOk(filledDocument());

        String body = readinessBody(s);

        assertThat(JsonPath.<Boolean>read(body, "$.ready")).isTrue();
        assertThat(JsonPath.<Boolean>read(body, "$.blocking.documentMissing")).isFalse();
        assertThat(JsonPath.<List<Object>>read(body, "$.blocking.missingRequired")).isEmpty();
        assertThat(JsonPath.<List<Object>>read(body, "$.blocking.emptyModules")).isEmpty();
        assertThat(JsonPath.<List<Object>>read(body, "$.blocking.unexplainedFiles")).isEmpty();
        assertThat(JsonPath.<List<Integer>>read(body, "$.warnings[*].no")).contains(5, 6, 10);
    }

    @Test
    @DisplayName("CHK-03: 선택 항목만 채운 모듈은 emptyModules가 아니라 missingRequired에 나온다")
    void optionalOnly() throws Exception {
        DocumentJson doc = saveOk(filledDocument().replaceData(1, DocumentJson.data("tools", "ERP")));

        String body = readinessBody(s);

        assertThat(JsonPath.<List<String>>read(body, "$.blocking.emptyModules")).doesNotContain(doc.id(1));
        assertThat(JsonPath.<List<String>>read(body,
                "$.blocking.missingRequired[?(@.moduleId == '" + doc.id(1) + "')].field"))
                .containsExactlyInAnyOrder("name", "cycle", "scheduleDetail", "procedure");
    }

    @Test
    @DisplayName("CHK-04: 항목은 모두 비었고 첨부만 있는 모듈은 emptyModules에 포함된다")
    void attachmentOnlyIsEmpty() throws Exception {
        driveFixture();
        DocumentJson doc = saveOk(filledDocument().replaceData(1, ModuleExamples.empty()).attach(1, f1));

        assertThat(JsonPath.<List<String>>read(readinessBody(s), "$.blocking.emptyModules")).containsExactly(doc.id(1));
    }

    @Test
    @DisplayName("CHK-05: f1, f2, f3이 모두 연결되지 않으면 unexplainedFiles 3개, 경로 포함, 폴더 자체는 목록에 없다")
    void unexplainedFiles() throws Exception {
        driveFixture();
        blankDocument();

        String body = readinessBody(s);

        assertThat(JsonPath.<List<String>>read(body, "$.blocking.unexplainedFiles[*].path"))
                .containsExactlyInAnyOrder("/f1.txt", "/F/f2.txt", "/F/sub/f3.txt");
        assertThat(JsonPath.<List<String>>read(body, "$.blocking.unexplainedFiles[*].name"))
                .containsExactlyInAnyOrder("f1.txt", "f2.txt", "f3.txt");
        assertThat(unexplained(s)).doesNotContain(folderF, folderSub);
    }

    @Test
    @DisplayName("CHK-06: f1을 제외하고 F를 첨부하면 unexplainedFiles가 비어 있다")
    void allExplained() throws Exception {
        driveFixture();
        saveOk(blankDocument().exclude(f1, "개인 메모").attach(1, folderF));

        assertThat(unexplained(s)).isEmpty();
    }

    @Test
    @DisplayName("CHK-07: 휴지통에 있는 f1은 누락 대상이 아니다")
    void trashedIsNotTarget() throws Exception {
        driveFixture();
        blankDocument();

        trash(f1);

        assertThat(unexplained(s)).containsExactlyInAnyOrder(f2, f3);
    }

    @Test
    @DisplayName("CHK-08: 필수 항목을 채우고 f1만 누락이면 ready=false, 막는 항목은 f1뿐이다")
    void onlyUnexplainedBlocks() throws Exception {
        driveFixture();
        saveOk(filledDocument().attach(1, folderF));

        String body = readinessBody(s);

        assertThat(JsonPath.<Boolean>read(body, "$.ready")).isFalse();
        assertThat(JsonPath.<Boolean>read(body, "$.blocking.documentMissing")).isFalse();
        assertThat(JsonPath.<List<Object>>read(body, "$.blocking.missingRequired")).isEmpty();
        assertThat(JsonPath.<List<Object>>read(body, "$.blocking.emptyModules")).isEmpty();
        assertThat(unexplained(s)).containsExactly(f1);
    }

    @Test
    @DisplayName("CHK-09: 시작 전 확인은 alice 200 / carol(인수자) 403 / dave 404")
    void authz() throws Exception {
        blankDocument();
        handoverStatus.start(s, g, bob, carol);

        get(readiness(s), ALICE).andExpect(status().isOk());
        get(readiness(s), CAROL).andExpect(status().isForbidden());
        get(readiness(s), DAVE).andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("CHK-10: 다른 스페이스 S2의 연결되지 않은 파일은 S의 확인에 나오지 않는다")
    void otherSpaceFilesAreIgnored() throws Exception {
        blankDocument();
        assign(alice, s2, bob);
        long foreign = uploadOne(s2, null, "x.txt", "x".getBytes());

        assertThat(unexplained(s)).doesNotContain(foreign).isEmpty();
    }
}
