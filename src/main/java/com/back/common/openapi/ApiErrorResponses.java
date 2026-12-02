package com.back.common.openapi;

import com.back.common.error.ErrorCode;
import com.back.common.error.GlobalExceptionHandler;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.examples.Example;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.responses.ApiResponse;
import io.swagger.v3.oas.models.responses.ApiResponses;
import java.util.Collection;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * operation에 오류 응답을 붙인다. 같은 상태 코드는 응답 하나로 묶고, 오류 코드마다 {@code ProblemDetail} 예시를 둔다.
 */
final class ApiErrorResponses {

    static final String PROBLEM_DETAIL = "ProblemDetail";
    static final String PROBLEM_JSON = "application/problem+json";

    /**
     * 엔드포인트마다 선언하지 않는 공통 오류. 문서에는 {@link OpenApiConfig}가 모든 엔드포인트에 자동으로 붙이거나,
     * 프레임워크가 만드는 응답(405, 406, 415 등)이라 따로 적지 않는다.
     */
    static final Set<ErrorCode> COMMON_CODES = EnumSet.of(
            ErrorCode.INVALID_INPUT, ErrorCode.UNAUTHENTICATED, ErrorCode.ACCESS_DENIED, ErrorCode.NOT_FOUND,
            ErrorCode.INTERNAL_ERROR, ErrorCode.CSRF_INVALID,
            ErrorCode.METHOD_NOT_ALLOWED, ErrorCode.NOT_ACCEPTABLE, ErrorCode.UNSUPPORTED_MEDIA_TYPE, ErrorCode.CONFLICT);

    private ApiErrorResponses() {
    }

    static void add(Operation operation, Collection<ErrorCode> errorCodes) {
        if (operation.getResponses() == null) {
            operation.setResponses(new ApiResponses());
        }
        for (ErrorCode errorCode : errorCodes) {
            String status = String.valueOf(errorCode.getStatus().value());
            ApiResponse response = operation.getResponses().computeIfAbsent(status, key -> new ApiResponse());
            MediaType mediaType = problemMediaType(response);
            if (mediaType.getExamples() != null && mediaType.getExamples().containsKey(errorCode.name())) {
                continue;
            }
            mediaType.addExamples(errorCode.name(), example(errorCode));
            response.setDescription(description(mediaType.getExamples().keySet()));
        }
    }

    private static MediaType problemMediaType(ApiResponse response) {
        if (response.getContent() == null) {
            response.setContent(new Content());
        }
        return response.getContent().computeIfAbsent(PROBLEM_JSON, key ->
                new MediaType().schema(new Schema<>().$ref("#/components/schemas/" + PROBLEM_DETAIL)));
    }

    private static Example example(ErrorCode errorCode) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("type", "about:blank");
        body.put("title", errorCode.getStatus().getReasonPhrase());
        body.put("status", errorCode.getStatus().value());
        body.put("detail", errorCode.getMessage());
        body.put(GlobalExceptionHandler.CODE, errorCode.name());
        return new Example().summary(errorCode.getMessage()).value(body);
    }

    private static String description(Set<String> codes) {
        if (codes.size() == 1) {
            return ErrorCode.valueOf(codes.iterator().next()).getMessage();
        }
        return "code에 따라 다음 중 하나: " + codes.stream().collect(Collectors.joining(", "));
    }
}
