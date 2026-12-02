package com.back.common.error;

import java.util.List;
import java.util.Map;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.csrf.CsrfException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

/**
 * 모든 오류를 RFC 9457 {@link ProblemDetail}로 응답한다. 메시지는 {@code detail}, 도메인 오류 코드는 {@code code}에 담는다.
 */
@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler extends ResponseEntityExceptionHandler {

    public static final String CODE = "code";
    public static final String ERRORS = "errors";

    @ExceptionHandler(BusinessException.class)
    public ResponseEntity<ProblemDetail> handleBusiness(BusinessException e) {
        ResponseEntity<ProblemDetail> response = problem(e.getErrorCode(), e.getMessage());
        e.getProperties().forEach(response.getBody()::setProperty);
        return response;
    }

    @ExceptionHandler(AuthenticationException.class)
    public ResponseEntity<ProblemDetail> handleAuthentication(AuthenticationException e) {
        return problem(ErrorCode.UNAUTHENTICATED, ErrorCode.UNAUTHENTICATED.getMessage());
    }

    @ExceptionHandler(CsrfException.class)
    public ResponseEntity<ProblemDetail> handleCsrf(CsrfException e) {
        return problem(ErrorCode.CSRF_INVALID, ErrorCode.CSRF_INVALID.getMessage());
    }

    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<ProblemDetail> handleAccessDenied(AccessDeniedException e) {
        return problem(ErrorCode.ACCESS_DENIED, ErrorCode.ACCESS_DENIED.getMessage());
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ProblemDetail> handleUnexpected(Exception e) {
        log.error("Unhandled exception", e);
        return problem(ErrorCode.INTERNAL_ERROR, ErrorCode.INTERNAL_ERROR.getMessage());
    }

    @Override
    protected @Nullable ResponseEntity<Object> handleMethodArgumentNotValid(
            MethodArgumentNotValidException ex, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        List<Map<String, String>> errors = ex.getBindingResult().getFieldErrors().stream()
                .map(fieldError -> Map.of(
                        "field", fieldError.getField(),
                        "message", String.valueOf(fieldError.getDefaultMessage())))
                .toList();
        ProblemDetail body = ProblemDetail.forStatusAndDetail(status, ErrorCode.INVALID_INPUT.getMessage());
        body.setProperty(CODE, ErrorCode.INVALID_INPUT.name());
        body.setProperty(ERRORS, errors);
        return handleExceptionInternal(ex, body, headers, status, request);
    }

    /** multipart 크기가 서블릿 한도(정책 한도 + 10MB)를 넘으면 걸린다. 정책 한도 판정은 업로드 서비스가 한다 (정책 8.2 제1항). */
    @Override
    protected @Nullable ResponseEntity<Object> handleMaxUploadSizeExceededException(
            MaxUploadSizeExceededException ex, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        ProblemDetail body = ProblemDetail.forStatusAndDetail(ErrorCode.FILE_TOO_LARGE.getStatus(),
                ErrorCode.FILE_TOO_LARGE.getMessage());
        body.setProperty(CODE, ErrorCode.FILE_TOO_LARGE.name());
        return handleExceptionInternal(ex, body, headers, ErrorCode.FILE_TOO_LARGE.getStatus(), request);
    }

    // 프레임워크 예외(404, 405 등)의 응답에도 공통 오류 코드를 붙인다. detail도 프레임워크 기본 문구(영어, 내부 표현) 대신
    // 그 코드의 사용자 문구로 바꾼다.
    @Override
    protected ResponseEntity<Object> createResponseEntity(
            @Nullable Object body, HttpHeaders headers, HttpStatusCode statusCode, WebRequest request) {
        if (body instanceof ProblemDetail problemDetail
                && (problemDetail.getProperties() == null || !problemDetail.getProperties().containsKey(CODE))) {
            ErrorCode errorCode = ErrorCode.fromStatus(statusCode.value());
            problemDetail.setProperty(CODE, errorCode.name());
            problemDetail.setDetail(errorCode.getMessage());
        }
        return super.createResponseEntity(body, headers, statusCode, request);
    }

    private ResponseEntity<ProblemDetail> problem(ErrorCode errorCode, String detail) {
        ProblemDetail body = ProblemDetail.forStatusAndDetail(errorCode.getStatus(), detail);
        body.setProperty(CODE, errorCode.name());
        return ResponseEntity.status(errorCode.getStatus()).body(body);
    }
}
