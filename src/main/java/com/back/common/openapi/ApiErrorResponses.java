package com.back.common.openapi;

import com.back.common.error.ErrorCode;
import com.back.common.error.GlobalExceptionHandler;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.PathItem;
import io.swagger.v3.oas.models.examples.Example;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.responses.ApiResponse;
import io.swagger.v3.oas.models.responses.ApiResponses;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * operation에 오류 응답을 붙인다. 같은 상태 코드는 응답 하나로 묶고, 오류 코드마다 {@code ProblemDetail} 예시를 둔다.
 */
final class ApiErrorResponses {

    static final String PROBLEM_DETAIL = "ProblemDetail";
    static final String PROBLEM_JSON = "application/problem+json";

    /** 모든 엔드포인트에 붙이는 공통 오류 */
    private static final List<ErrorCode> EVERY_OPERATION =
            List.of(ErrorCode.INVALID_INPUT, ErrorCode.UNAUTHENTICATED, ErrorCode.ACCESS_DENIED, ErrorCode.INTERNAL_ERROR);

    private ApiErrorResponses() {
    }

    /**
     * 공통 오류({@link ErrorCode#COMMON}) 가운데 문서에 적을 것을 붙인다.
     * <ul>
     *   <li>모든 엔드포인트: 400·401·403·500</li>
     *   <li>상태를 바꾸는 요청(GET이 아닌 것): CSRF 403</li>
     *   <li>경로 변수로 대상을 가리키는 엔드포인트: 404 (볼 수 없는 대상도 404로 답한다. 정책 4.3 제5항)</li>
     * </ul>
     * 405·406·409·415는 프레임워크가 만드는 응답이라 적지 않는다.
     */
    static void addCommon(Operation operation, PathItem.HttpMethod method, String path) {
        add(operation, EVERY_OPERATION);
        if (method != PathItem.HttpMethod.GET) {
            add(operation, List.of(ErrorCode.CSRF_INVALID));
        }
        if (path.contains("{")) {
            add(operation, List.of(ErrorCode.NOT_FOUND));
        }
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
