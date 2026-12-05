package com.back.handover;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.back.support.GroupTestSupport;
import com.jayway.jsonpath.JsonPath;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 모듈 정보 조회 {@code GET /api/v1/handover-documents/module-types} (정책 9.2, 별표 1·2). */
class HandoverModuleTypeApiTest extends GroupTestSupport {

    private static final String URL = "/api/v1/handover-documents/module-types";

    private String body() throws Exception {
        return get(URL, DAVE).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
    }

    @Test
    @DisplayName("MOD-01: 로그인하면 200. 10종이 별표 1 순서, OVERVIEW는 repeatable=false·deletable=false, 기본 모듈은 7종")
    void moduleTypes() throws Exception {
        String body = body();

        assertThat(JsonPath.<List<String>>read(body, "$.modules[*].type")).containsExactly(
                "OVERVIEW", "ROUTINE_TASK", "ONGOING_WORK", "ACCOUNT_ACCESS", "CONTACT", "DOCUMENT_LOCATION",
                "CAUTION", "ASSET", "BUDGET", "FREE_NOTE");
        assertThat(JsonPath.<Boolean>read(body, "$.modules[0].repeatable")).isFalse();
        assertThat(JsonPath.<Boolean>read(body, "$.modules[0].deletable")).isFalse();
        assertThat(JsonPath.<List<String>>read(body, "$.modules[?(@.defaultModule == true)].type")).containsExactly(
                "OVERVIEW", "ROUTINE_TASK", "ONGOING_WORK", "ACCOUNT_ACCESS", "CONTACT", "DOCUMENT_LOCATION",
                "CAUTION");
        assertThat(JsonPath.<List<Integer>>read(body, "$.checklist[*].no"))
                .as("점검 목록 정의도 함께 준다").containsExactly(1, 2, 3, 4, 5, 6, 7, 8, 9, 10);
    }

    @Test
    @DisplayName("MOD-03: 모든 선택지에 코드와 한글 이름이 있다. ROUTINE_TASK.cycle은 7개, CAUTION.severity는 선택 항목")
    void options() throws Exception {
        String body = body();

        List<Map<String, Object>> selects = JsonPath.read(body, "$.modules[*].fields[?(@.type == 'SELECT')]");
        assertThat(selects).isNotEmpty().allSatisfy(field -> {
            List<Map<String, String>> options = JsonPath.read(field, "$.options");
            assertThat(options).as(field.get("key").toString()).isNotEmpty().allSatisfy(option -> {
                assertThat(option.get("code")).matches("[A-Z_]+");
                assertThat(option.get("label")).isNotBlank();
            });
        });
        assertThat(JsonPath.<List<Object>>read(body,
                "$.modules[?(@.type == 'ROUTINE_TASK')].fields[?(@.key == 'cycle')].options[*]")).hasSize(7);
        assertThat(JsonPath.<List<Boolean>>read(body,
                "$.modules[?(@.type == 'CAUTION')].fields[?(@.key == 'severity')].required")).containsExactly(false);
    }

    @Test
    @DisplayName("MOD-04: ACCOUNT_ACCESS에는 상단 안내(\"비밀번호는 적지 마세요…\")가 있고 비밀번호 항목이 없다")
    void accountAccessHasNoPassword() throws Exception {
        String body = body();

        assertThat(JsonPath.<List<String>>read(body, "$.modules[?(@.type == 'ACCOUNT_ACCESS')].notice"))
                .singleElement().asString().startsWith("비밀번호는 적지 마세요");
        assertThat(JsonPath.<List<String>>read(body, "$.modules[?(@.type == 'ACCOUNT_ACCESS')].fields[*].key"))
                .isNotEmpty().noneMatch(key -> key.toLowerCase().contains("password"));
        assertThat(JsonPath.<List<String>>read(body, "$.modules[?(@.type == 'ACCOUNT_ACCESS')].fields[*].label"))
                .noneMatch(label -> label.equals("비밀번호"));
    }

    @Test
    @DisplayName("MOD-05: 비로그인 조회는 401")
    void anonymous() throws Exception {
        get(URL, ANON).andExpect(status().isUnauthorized());
    }
}
