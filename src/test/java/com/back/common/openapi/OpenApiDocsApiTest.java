package com.back.common.openapi;

import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItems;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.back.common.error.ErrorCode;
import com.back.group.application.GroupWithdrawalGuard;
import com.back.support.ApiTest;
import java.util.Arrays;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class OpenApiDocsApiTest extends ApiTest {

    @Test
    @DisplayName("NFR-05: /v3/api-docs는 인증 없이 열리고 ProblemDetail 오류 스키마와 오류 코드 enum을 노출한다")
    void errorSchemaExposed() throws Exception {
        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.components.schemas.ProblemDetail.properties.code.enum",
                        hasItems("INVALID_INPUT", "UNAUTHENTICATED", "ACCESS_DENIED", "NOT_FOUND")))
                .andExpect(jsonPath("$.components.schemas.ProblemDetail.properties.errors.items.$ref")
                        .value("#/components/schemas/FieldError"));
    }

    @Test
    @DisplayName("NFR-05: 엔드포인트마다 공통 오류 응답(400·401·403·500)이 ProblemDetail로 선언된다")
    void commonErrorResponsesAttached() throws Exception {
        String responses = "$.paths['/api/v1/test-probe/validation'].post.responses";
        String schemaRef = "content['application/problem+json'].schema.$ref";

        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath(responses + "['400']." + schemaRef).value("#/components/schemas/ProblemDetail"))
                .andExpect(jsonPath(responses + "['401']." + schemaRef).value("#/components/schemas/ProblemDetail"))
                .andExpect(jsonPath(responses + "['403']." + schemaRef).value("#/components/schemas/ProblemDetail"))
                .andExpect(jsonPath(responses + "['500']." + schemaRef).value("#/components/schemas/ProblemDetail"));
    }

    @Test
    @DisplayName("S2: 경로 변수로 대상을 가리키는 엔드포인트에는 404가 선언되고, 그렇지 않은 엔드포인트에는 없다 (정책 4.3 제5항)")
    void notFoundDeclaredOnResourcePaths() throws Exception {
        String schemaRef = "content['application/problem+json'].schema.$ref";

        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.paths['/api/v1/groups/{groupId}'].get.responses['404']." + schemaRef)
                        .value("#/components/schemas/ProblemDetail"))
                .andExpect(jsonPath("$.paths['/api/v1/spaces/{spaceId}'].patch.responses['404']").exists())
                .andExpect(jsonPath("$.paths['/api/v1/spaces/{spaceId}/deletion-request/approve'].post.responses['404']")
                        .exists())
                .andExpect(jsonPath("$.paths['/api/v1/invitations/{invitationId}/accept'].post.responses['404']").exists())
                .andExpect(jsonPath("$.paths['/api/v1/groups'].post.responses['404']").doesNotExist())
                .andExpect(jsonPath("$.paths['/api/v1/users/me/invitations'].get.responses['404']").doesNotExist());
    }

    @Test
    @DisplayName("S1: 회원·인증 엔드포인트가 노출되고, CSRF 토큰 인자는 요청 파라미터로 드러나지 않는다")
    void authEndpointsExposed() throws Exception {
        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.paths['/api/v1/auth/login'].post").exists())
                .andExpect(jsonPath("$.paths['/api/v1/auth/login/mfa'].post").exists())
                .andExpect(jsonPath("$.paths['/api/v1/auth/sessions'].get").exists())
                .andExpect(jsonPath("$.paths['/api/v1/users/me'].get").exists())
                .andExpect(jsonPath("$.paths['/api/v1/users/me/2fa/setup'].post").exists())
                .andExpect(jsonPath("$.paths['/api/v1/auth/csrf'].get.parameters").doesNotExist())
                .andExpect(jsonPath("$.components.schemas.ProblemDetail.properties.code.enum",
                        hasItems("ACCOUNT_LOCKED", "EMAIL_NOT_VERIFIED", "REAUTH_FAILED", "CSRF_INVALID")));
    }

    @Test
    @DisplayName("S2: 그룹·초대·스페이스·삭제 요청 엔드포인트와 새 오류 코드가 노출된다")
    void groupEndpointsExposed() throws Exception {
        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.paths['/api/v1/groups'].post").exists())
                .andExpect(jsonPath("$.paths['/api/v1/groups/{groupId}/owner-transfer'].post").exists())
                .andExpect(jsonPath("$.paths['/api/v1/groups/{groupId}/invitations'].post").exists())
                .andExpect(jsonPath("$.paths['/api/v1/invitations/{invitationId}/accept'].post").exists())
                .andExpect(jsonPath("$.paths['/api/v1/users/me/invitations'].get").exists())
                .andExpect(jsonPath("$.paths['/api/v1/spaces/{spaceId}/forced-reassignment'].post").exists())
                .andExpect(jsonPath("$.paths['/api/v1/spaces/{spaceId}/deletion-request/approve'].post").exists())
                .andExpect(jsonPath("$.components.schemas.ProblemDetail.properties.code.enum",
                        hasItems("NOT_GROUP_MEMBER", "OWNER_MUST_TRANSFER", "HANDOVER_IN_PROGRESS",
                                "INVITATION_NOT_PENDING", "SELF_APPROVAL_NOT_ALLOWED")));
    }

    private static final String PROBLEM = "content['application/problem+json']";
    private static final String GROUP_DELETION = "$.paths['/api/v1/groups/{groupId}/deletion'].post.responses";

    @Test
    @DisplayName("OAS-02, OAS-11: 그룹 삭제의 409 예시에 HANDOVER_IN_PROGRESS, 400 예시에 GROUP_NAME_MISMATCH·REAUTH_FAILED가 사용자 문구와 함께 있다")
    void groupDeletionErrorsDeclared() throws Exception {
        String conflict = GROUP_DELETION + "['409']." + PROBLEM + ".examples";
        String badRequest = GROUP_DELETION + "['400']." + PROBLEM + ".examples";

        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath(conflict + ".HANDOVER_IN_PROGRESS.value.code").value("HANDOVER_IN_PROGRESS"))
                .andExpect(jsonPath(conflict + ".HANDOVER_IN_PROGRESS.value.status").value(409))
                .andExpect(jsonPath(conflict + ".HANDOVER_IN_PROGRESS.value.detail")
                        .value(ErrorCode.HANDOVER_IN_PROGRESS.getMessage()))
                .andExpect(jsonPath(conflict + ".HANDOVER_IN_PROGRESS.value.detail", not(containsString("HANDOVER"))))
                .andExpect(jsonPath(badRequest + ".GROUP_NAME_MISMATCH.value.code").value("GROUP_NAME_MISMATCH"))
                .andExpect(jsonPath(badRequest + ".REAUTH_FAILED.value.code").value("REAUTH_FAILED"))
                .andExpect(jsonPath(badRequest + ".INVALID_INPUT.value.code").value("INVALID_INPUT"))
                .andExpect(jsonPath(GROUP_DELETION + "['409']." + PROBLEM + ".schema.$ref")
                        .value("#/components/schemas/ProblemDetail"));
    }

    @Test
    @DisplayName("OAS-04: 세션 쿠키 보안 스킴이 있고, 로그인·가입·CSRF 조회는 인증 없이 호출한다(security: [])")
    void securitySchemes() throws Exception {
        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.components.securitySchemes.cookieAuth.type").value("apiKey"))
                .andExpect(jsonPath("$.components.securitySchemes.cookieAuth.in").value("cookie"))
                .andExpect(jsonPath("$.components.securitySchemes.cookieAuth.name").value("SESSION"))
                .andExpect(jsonPath("$.security[0].cookieAuth").exists())
                .andExpect(jsonPath("$.paths['/api/v1/auth/login'].post.security", hasSize(0)))
                .andExpect(jsonPath("$.paths['/api/v1/users'].post.security", hasSize(0)))
                .andExpect(jsonPath("$.paths['/api/v1/auth/csrf'].get.security", hasSize(0)))
                .andExpect(jsonPath("$.paths['/api/v1/groups'].post.security").doesNotExist());
    }

    @Test
    @DisplayName("OAS-05: Swagger UI 초기화 스크립트가 XSRF-TOKEN 쿠키를 X-XSRF-TOKEN 헤더로 보낸다 (springdoc은 csrf 설정을 swagger-config가 아니라 이 스크립트에 넣는다)")
    void swaggerUiCsrfEnabled() throws Exception {
        mockMvc.perform(get("/swagger-ui/swagger-initializer.js"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("requestInterceptor")))
                .andExpect(content().string(containsString("document.cookie")))
                .andExpect(content().string(containsString("XSRF-TOKEN")))
                .andExpect(content().string(containsString("X-XSRF-TOKEN")));
        mockMvc.perform(get("/v3/api-docs/swagger-config"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.persistAuthorization").value(true))
                .andExpect(jsonPath("$.displayRequestDuration").value(true))
                .andExpect(jsonPath("$.operationsSorter").value("method"));
    }

    @Test
    @DisplayName("OAS-14: 상태를 바꾸는 요청의 403 예시에 ACCESS_DENIED·CSRF_INVALID가 있고, ProblemDetail에 추가 속성이 문서화된다")
    void csrfErrorAndProblemDetailExtensions() throws Exception {
        String createGroup403 = "$.paths['/api/v1/groups'].post.responses['403']." + PROBLEM + ".examples";
        String listGroups403 = "$.paths['/api/v1/groups'].get.responses['403']." + PROBLEM + ".examples";
        String problem = "$.components.schemas.ProblemDetail.properties";

        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath(createGroup403 + ".ACCESS_DENIED.value.code").value("ACCESS_DENIED"))
                .andExpect(jsonPath(createGroup403 + ".CSRF_INVALID.value.code").value("CSRF_INVALID"))
                .andExpect(jsonPath(listGroups403 + ".CSRF_INVALID").doesNotExist())
                .andExpect(jsonPath(problem + ".unlockAt.format").value("date-time"))
                .andExpect(jsonPath(problem + ".reasons.items.enum", containsInAnyOrder(
                        Arrays.stream(GroupWithdrawalGuard.Reason.values()).map(Enum::name).toArray())))
                .andExpect(jsonPath(problem + ".failed.items.$ref").value("#/components/schemas/FileFailedRes"))
                .andExpect(jsonPath("$.components.schemas.FileFailedRes").exists())
                .andExpect(jsonPath(problem + ".skipped").exists());
    }
}
