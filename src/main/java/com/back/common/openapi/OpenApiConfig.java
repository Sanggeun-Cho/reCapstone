package com.back.common.openapi;

import static com.back.common.openapi.ApiErrorResponses.PROBLEM_DETAIL;

import com.back.common.error.ErrorCode;
import com.back.common.error.GlobalExceptionHandler;
import com.back.common.security.SecurityConfig;
import io.swagger.v3.core.jackson.ModelResolver;
import io.swagger.v3.core.jackson.TypeNameResolver;
import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.PathItem;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.media.ArraySchema;
import io.swagger.v3.oas.models.media.IntegerSchema;
import io.swagger.v3.oas.models.media.ObjectSchema;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.media.StringSchema;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springdoc.core.customizers.OperationCustomizer;
import org.springdoc.core.providers.ObjectMapperProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * OpenAPI 문서의 공통 설정.
 * <ul>
 *   <li>태그 순서와 설명({@link ApiTags}), 세션 쿠키 보안 스킴</li>
 *   <li>{@code ProblemDetail} 오류 스키마와 오류 코드 enum</li>
 *   <li>모든 엔드포인트의 공통 오류(400·401·403·500), 상태를 바꾸는 요청의 CSRF 403,
 *       경로 변수로 대상을 가리키는 엔드포인트의 404 (볼 수 없는 대상도 404로 답한다. 정책 4.3 제5항)</li>
 *   <li>엔드포인트별 오류: 컨트롤러 메서드의 {@link ApiErrors}</li>
 * </ul>
 */
@Configuration(proxyBeanMethods = false)
public class OpenApiConfig {

    static final String COOKIE_AUTH = "cookieAuth";
    static final String FIELD_ERROR = "FieldError";

    private static final String DESCRIPTION = """
            인계점(업무 인수인계 플랫폼) REST API.

            **인증**: 서버 세션을 쓴다. 로그인하면 `SESSION` 쿠키(HttpOnly)를 받고, 브라우저가 이후 요청에 자동으로 붙인다.

            **CSRF**: 상태를 바꾸는 요청(POST·PUT·PATCH·DELETE)에는 `X-XSRF-TOKEN` 헤더가 필요하다. \
            `GET /api/v1/auth/csrf`를 호출하면 `XSRF-TOKEN` 쿠키를 받고, 그 값을 헤더로 보낸다. \
            Swagger UI는 쿠키를 읽어 헤더를 자동으로 보낸다.

            **시각**: 응답의 시각은 모두 ISO-8601 UTC 문자열이다 (예: `2026-12-01T05:30:00Z`).

            **오류**: 오류는 RFC 9457 `ProblemDetail`로 응답한다. 화면은 `code`로 분기하고, `detail`은 사용자에게 보여 줄 문구다.
            """;

    private static final List<ErrorCode> COMMON_ERRORS =
            List.of(ErrorCode.INVALID_INPUT, ErrorCode.UNAUTHENTICATED, ErrorCode.ACCESS_DENIED, ErrorCode.INTERNAL_ERROR);

    @Bean
    public OpenAPI openAPI() {
        return new OpenAPI()
                .info(new Info().title("인계점 API").version("v1").description(DESCRIPTION))
                .tags(new ArrayList<>(ApiTags.ORDERED))
                .components(new Components().addSecuritySchemes(COOKIE_AUTH, new SecurityScheme()
                        .type(SecurityScheme.Type.APIKEY)
                        .in(SecurityScheme.In.COOKIE)
                        .name(SecurityConfig.SESSION_COOKIE)
                        .description("로그인하면 받는 세션 쿠키. 상태를 바꾸는 요청에는 X-XSRF-TOKEN 헤더도 필요하다.")))
                .addSecurityItem(new SecurityRequirement().addList(COOKIE_AUTH));
    }

    /**
     * DTO에 중첩된 record의 스키마 이름에 바깥 DTO 이름을 붙인다 ({@code GroupDto.DetailRes} → {@code GroupDetailRes}).
     * 기본 이름은 중첩 클래스의 짧은 이름이라 {@code DetailRes}처럼 도메인끼리 겹치고, 겹치면 한 스키마가 다른 스키마를 덮어쓴다.
     */
    @Bean
    public ModelResolver dtoSchemaNameResolver(ObjectMapperProvider objectMapperProvider) {
        return new ModelResolver(objectMapperProvider.jsonMapper(), new DtoTypeNameResolver());
    }

    static final class DtoTypeNameResolver extends TypeNameResolver {

        private static final String DTO_SUFFIX = "Dto";

        @Override
        protected String nameForClass(Class<?> cls, Set<Options> options) {
            String name = super.nameForClass(cls, options);
            Class<?> enclosing = cls.getEnclosingClass();
            if (enclosing == null || !name.equals(cls.getSimpleName()) || !enclosing.getSimpleName().endsWith(DTO_SUFFIX)) {
                return name;
            }
            String domain = enclosing.getSimpleName();
            return domain.substring(0, domain.length() - DTO_SUFFIX.length()) + name;
        }
    }

    /** 컨트롤러 메서드의 {@link ApiErrors}를 읽어 엔드포인트별 오류 응답을 붙인다. */
    @Bean
    public OperationCustomizer apiErrorsCustomizer() {
        return (operation, handlerMethod) -> {
            ApiErrors apiErrors = handlerMethod.getMethodAnnotation(ApiErrors.class);
            if (apiErrors != null) {
                ApiErrorResponses.add(operation, Arrays.asList(apiErrors.value()));
            }
            return operation;
        };
    }

    @Bean
    public OpenApiCustomizer problemDetailCustomizer() {
        return openApi -> {
            if (openApi.getComponents() == null) {
                openApi.setComponents(new Components());
            }
            openApi.getComponents()
                    .addSchemas(FIELD_ERROR, fieldErrorSchema())
                    .addSchemas(PROBLEM_DETAIL, problemDetailSchema());

            if (openApi.getPaths() == null) {
                return;
            }
            openApi.getPaths().forEach((path, pathItem) -> pathItem.readOperationsMap().forEach((method, operation) -> {
                ApiErrorResponses.add(operation, COMMON_ERRORS);
                if (method != PathItem.HttpMethod.GET) {
                    ApiErrorResponses.add(operation, List.of(ErrorCode.CSRF_INVALID));
                }
                if (path.contains("{")) {
                    ApiErrorResponses.add(operation, List.of(ErrorCode.NOT_FOUND));
                }
            }));
        };
    }

    private static Schema<?> problemDetailSchema() {
        List<String> codes = Arrays.stream(ErrorCode.values()).map(Enum::name).toList();
        return new ObjectSchema()
                .description("RFC 9457 오류 응답")
                .addProperty("type", new StringSchema().format("uri"))
                .addProperty("title", new StringSchema())
                .addProperty("status", new IntegerSchema())
                .addProperty("detail", new StringSchema().description("사용자에게 보여 줄 문구 (무슨 일이 일어났는지와 어떻게 하면 되는지)"))
                .addProperty("instance", new StringSchema().format("uri"))
                .addProperty(GlobalExceptionHandler.CODE, new StringSchema()._enum(codes).description("도메인 오류 코드. 화면은 이 값으로 분기한다"))
                .addProperty(GlobalExceptionHandler.ERRORS, new ArraySchema()
                        .items(new Schema<>().$ref("#/components/schemas/" + FIELD_ERROR))
                        .description("입력 검증 오류 (INVALID_INPUT일 때)"))
                .addProperty("unlockAt", new StringSchema().format("date-time")
                        .description("잠금이 풀리는 시각, ISO-8601 UTC (ACCOUNT_LOCKED일 때)"))
                .addProperty("reasons", new ArraySchema()
                        .items(new StringSchema()._enum(List.of("OWNER", "ASSIGNEE")))
                        .description("탈퇴를 막는 이유 (WITHDRAWAL_BLOCKED일 때). OWNER: OWNER인 그룹이 있음, ASSIGNEE: 담당 중인 스페이스가 있음"))
                .addProperty("failed", new ArraySchema()
                        .items(new Schema<>().$ref("#/components/schemas/FileFailedRes"))
                        .description("올리지 못한 파일과 이유 (업로드가 한 건도 성공하지 못했을 때)"))
                .addProperty("skipped", new ArraySchema()
                        .items(new StringSchema())
                        .description("같은 이름이 있어 건너뛴 파일 이름 (업로드가 한 건도 성공하지 못했을 때)"))
                .required(List.of("status", GlobalExceptionHandler.CODE));
    }

    private static Schema<?> fieldErrorSchema() {
        return new ObjectSchema()
                .addProperty("field", new StringSchema().description("요청 필드 이름"))
                .addProperty("message", new StringSchema().description("사용자에게 보여 줄 문구"));
    }
}
