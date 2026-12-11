package com.back.common.openapi;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.back.support.ApiTest;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.TestPropertySource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;
import tools.jackson.databind.node.StringNode;

/**
 * 실제 앱과 같은 계약을 검사한다. 테스트 전용 엔드포인트(test-probe)는 문서에서 뺀다.
 * 설정이 달라 애플리케이션 컨텍스트를 따로 띄운다.
 */
@TestPropertySource(properties = "springdoc.paths-to-exclude=/api/v1/test-probe/**")
class OpenApiContractTest extends ApiTest {

    private static final List<String> TAG_ORDER =
            List.of("인증", "회원", "그룹", "초대", "스페이스", "스페이스 삭제", "파일", "휴지통", "인수인계서", "인계", "챗봇", "운영", "알림");
    private static final List<String> HTTP_METHODS = List.of("get", "put", "post", "delete", "patch");

    private JsonNode document;

    @BeforeEach
    void loadDocument() throws Exception {
        String json = mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        document = OpenApiSnapshot.parse(json);
    }

    @Test
    @DisplayName("OAS-01: 모든 operation에 지정한 한국어 태그와 summary가 있고, 태그 순서가 고정되어 있다")
    void everyOperationTaggedAndSummarized() {
        List<String> tagNames = new ArrayList<>();
        document.get("tags").forEach(tag -> tagNames.add(tag.get("name").asString()));
        assertThat(tagNames).containsExactlyElementsOf(TAG_ORDER);

        List<String> problems = new ArrayList<>();
        document.get("paths").properties().forEach(path -> HTTP_METHODS.forEach(method -> {
            JsonNode operation = path.getValue().get(method);
            if (operation == null) {
                return;
            }
            String name = method.toUpperCase() + " " + path.getKey();
            JsonNode tags = operation.get("tags");
            if (tags == null || tags.isEmpty()) {
                problems.add(name + ": 태그 없음");
            } else {
                tags.forEach(tag -> {
                    if (!TAG_ORDER.contains(tag.asString())) {
                        problems.add(name + ": 지정하지 않은 태그 " + tag.asString());
                    }
                });
            }
            if (operation.get("summary") == null || operation.get("summary").asString().isBlank()) {
                problems.add(name + ": summary 없음");
            }
        }));
        assertThat(problems).isEmpty();
        assertThat(document.get("paths").propertyNames()).noneMatch(path -> path.startsWith("/api/v1/test-probe"));
    }

    @Test
    @DisplayName("OAS-15: DTO에 중첩된 요청·응답 스키마는 바깥 DTO 이름을 붙여 도메인끼리 이름이 겹치지 않는다")
    void nestedDtoSchemasAreQualified() {
        List<String> schemas = new ArrayList<>(document.get("components").get("schemas").propertyNames());

        assertThat(schemas)
                .contains("GroupDetailRes", "SpaceDetailRes", "UserDetailRes", "FileDetailRes", "SessionDetailRes",
                        "GroupRes", "SpaceRes", "InvitationRes", "GroupNameReq", "SpaceNameReq")
                .doesNotContain("DetailRes", "Res", "SummaryRes", "NameReq");
        assertThat(document.at("/paths/~1api~1v1~1groups~1{groupId}/get/responses/200/content/*~1*/schema/$ref").asString())
                .isEqualTo("#/components/schemas/GroupDetailRes");
    }

    @Test
    @DisplayName("OAS-06: /v3/api-docs가 저장소의 스냅샷(docs/openapi.json)과 같다")
    void matchesSnapshot() throws Exception {
        if (OpenApiSnapshot.updateRequested()) {
            OpenApiSnapshot.write(document);
            return;
        }
        Optional<JsonNode> snapshot = OpenApiSnapshot.read();
        assertThat(snapshot).as("스냅샷이 없습니다. `%s`로 만드세요.", OpenApiSnapshot.UPDATE_COMMAND).isPresent();

        Optional<String> difference = OpenApiSnapshot.compare(snapshot.get(), document);
        assertThat(difference).as(difference.orElse("")).isEmpty();
    }

    @Test
    @DisplayName("OAS-07: 엔드포인트에 필드가 추가되면 비교가 실패하고, 메시지에 달라진 경로와 갱신 방법이 있다")
    void reportsChangedPaths() {
        JsonNode changed = document.deepCopy();
        ObjectNode properties = (ObjectNode) changed.get("components").get("schemas").get("GroupNameReq").get("properties");
        properties.set("color", ((ObjectNode) properties.get("name").deepCopy()).set("type", StringNode.valueOf("string")));

        Optional<String> difference = OpenApiSnapshot.compare(document, changed);

        assertThat(difference).isPresent();
        assertThat(difference.get())
                .contains("$['components']['schemas']['GroupNameReq']['properties']['color'] (추가됨)")
                .contains(OpenApiSnapshot.UPDATE_COMMAND);
    }
}
