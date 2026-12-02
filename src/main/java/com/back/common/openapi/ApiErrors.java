package com.back.common.openapi;

import com.back.common.error.ErrorCode;
import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 엔드포인트가 공통 오류({@link ApiErrorResponses#COMMON_CODES}) 외에 돌려줄 수 있는 오류 코드를 선언한다.
 * OpenAPI 문서에는 상태 코드별로 묶여 {@code ProblemDetail} 예시로 나간다.
 */
@Documented
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
public @interface ApiErrors {

    ErrorCode[] value();
}
