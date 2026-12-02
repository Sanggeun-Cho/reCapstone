package com.back.common.error;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.matchesPattern;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.back.support.ApiTest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;

class ErrorResponseApiTest extends ApiTest {

    private static final String PROBE = "/api/v1/test-probe";

    @Test
    @DisplayName("인증 없이 보호된 경로를 호출하면 401 ProblemDetail")
    void unauthenticated() throws Exception {
        mockMvc.perform(get(PROBE + "/business-error"))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
    }

    @Test
    @DisplayName("존재하지 않는 경로도 인증 없이는 401 (기본 거부)")
    void unknownPathWithoutAuthentication() throws Exception {
        mockMvc.perform(get("/api/v1/no-such-resource"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
    }

    @Test
    @DisplayName("NFR-01: 서블릿이 multipart 크기 초과로 거부하면 413 FILE_TOO_LARGE ProblemDetail")
    void uploadTooLarge() throws Exception {
        mockMvc.perform(get(PROBE + "/upload-too-large").with(user("alice")))
                .andExpect(status().isContentTooLarge())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("FILE_TOO_LARGE"));
    }

    @Test
    @DisplayName("권한이 없으면 403 ProblemDetail")
    void accessDenied() throws Exception {
        mockMvc.perform(get(PROBE + "/denied").with(user("alice")))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));
    }

    @Test
    @DisplayName("도메인 예외는 오류 코드의 상태와 메시지(detail)로 응답한다")
    void businessException() throws Exception {
        mockMvc.perform(get(PROBE + "/business-error").with(user("alice")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONFLICT"))
                .andExpect(jsonPath("$.detail").value("이미 진행 중인 인계가 있습니다."));
    }

    @Test
    @DisplayName("입력 검증 실패는 400과 필드별 오류")
    void validationError() throws Exception {
        mockMvc.perform(post(PROBE + "/validation").with(user("alice")).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT"))
                .andExpect(jsonPath("$.errors[0].field").value("name"));
    }

    @Test
    @DisplayName("읽을 수 없는 요청 본문은 400 INVALID_INPUT")
    void malformedBody() throws Exception {
        mockMvc.perform(post(PROBE + "/validation").with(user("alice")).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{not json"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
    }

    @Test
    @DisplayName("인증된 사용자가 없는 경로를 호출하면 404 NOT_FOUND")
    void notFound() throws Exception {
        mockMvc.perform(get("/api/v1/no-such-resource").with(user("alice")))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
    }

    @Test
    @DisplayName("지원하지 않는 메서드는 405 METHOD_NOT_ALLOWED")
    void methodNotAllowed() throws Exception {
        mockMvc.perform(post(PROBE + "/denied").with(user("alice")).with(csrf()))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(jsonPath("$.code").value("METHOD_NOT_ALLOWED"));
    }

    @Test
    @DisplayName("OAS-10: 예상하지 못한 예외는 500 INTERNAL_ERROR이고, detail은 고정 문구이며 예외 메시지·클래스 이름을 노출하지 않는다")
    void unexpectedException() throws Exception {
        mockMvc.perform(get(PROBE + "/unexpected").with(user("alice")))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.code").value("INTERNAL_ERROR"))
                .andExpect(jsonPath("$.detail").value("요청을 처리하지 못했습니다. 잠시 뒤 다시 시도해 주세요."))
                .andExpect(content().string(not(containsString("boom"))))
                .andExpect(content().string(not(containsString("IllegalStateException"))));
    }

    @Test
    @DisplayName("프레임워크가 만든 오류 응답(405, 읽을 수 없는 본문)도 detail에 공통 코드의 사용자 문구를 쓴다")
    void frameworkErrorsUseUserMessages() throws Exception {
        mockMvc.perform(post(PROBE + "/denied").with(user("alice")).with(csrf()))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(jsonPath("$.detail").value(ErrorCode.METHOD_NOT_ALLOWED.getMessage()));
        mockMvc.perform(post(PROBE + "/validation").with(user("alice")).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{not json"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value(ErrorCode.INVALID_INPUT.getMessage()));
    }

    @Test
    @DisplayName("OAS-12: 영어로 요청해도 필드 검증 메시지는 한국어 사용자 문구이고 오류 코드 이름을 담지 않는다")
    void validationMessagesAreKorean() throws Exception {
        String longPhone = "1".repeat(21);
        mockMvc.perform(post("/api/v1/users").with(csrf())
                        .header(HttpHeaders.ACCEPT_LANGUAGE, "en-US")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"not-an-email","password":"short","name":" ","workPhone":"%s"}
                                """.formatted(longPhone)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT"))
                .andExpect(jsonPath("$.detail").value(ErrorCode.INVALID_INPUT.getMessage()))
                .andExpect(jsonPath("$.errors[?(@.field == 'email')].message").value(hasItem("이메일 형식이 올바르지 않습니다.")))
                .andExpect(jsonPath("$.errors[?(@.field == 'password')].message").value(hasItem("8자 이상 64자 이하로 입력하세요.")))
                .andExpect(jsonPath("$.errors[?(@.field == 'name')].message").value(hasItem("필수 입력 항목입니다.")))
                .andExpect(jsonPath("$.errors[?(@.field == 'workPhone')].message").value(hasItem("20자 이하로 입력하세요.")))
                .andExpect(content().string(not(containsString("must"))))
                .andExpect(jsonPath("$.errors[*].message", everyItem(not(matchesPattern(".*[A-Z_]{3,}.*")))));
    }
}
