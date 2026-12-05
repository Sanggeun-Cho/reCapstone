package com.back.common.openapi;

import static org.assertj.core.api.Assertions.assertThat;

import com.back.common.error.ErrorCode;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.type.filter.AnnotationTypeFilter;
import org.springframework.util.ClassUtils;
import org.springframework.web.bind.annotation.RestController;

class ApiErrorsCoverageTest {

    /**
     * 아직 구현되지 않은 슬라이스가 쓸 코드. 그 슬라이스를 구현하면서 엔드포인트에 선언하고 여기서 뺀다.
     */
    private static final Map<ErrorCode, String> RESERVED = Map.of(
            ErrorCode.TRASH_NOT_EMPTY, "S5 인계 시작에서 쓴다 (정책 8.5)",
            ErrorCode.HANDOVER_NOT_READY, "S5 인계 시작에서 쓴다 (정책 9.4)");

    @Test
    @DisplayName("OAS-03: 공통 오류와 예약 코드를 뺀 모든 오류 코드는 적어도 한 엔드포인트의 @ApiErrors에 선언된다")
    void everyDomainErrorIsDeclared() throws Exception {
        Set<ErrorCode> declared = EnumSet.noneOf(ErrorCode.class);
        declaredErrors().values().forEach(declared::addAll);

        Set<ErrorCode> missing = EnumSet.allOf(ErrorCode.class);
        missing.removeAll(ErrorCode.COMMON);
        missing.removeAll(RESERVED.keySet());
        missing.removeAll(declared);

        assertThat(missing).as("어느 엔드포인트에도 @ApiErrors로 선언되지 않은 오류 코드").isEmpty();
    }

    @Test
    @DisplayName("OAS-03: 예약 코드와 공통 오류는 @ApiErrors에 선언하지 않는다 (예약 코드를 선언했다면 예약 목록에서 뺀다)")
    void reservedAndCommonCodesAreNotDeclared() throws Exception {
        declaredErrors().forEach((endpoint, codes) -> assertThat(codes).as(endpoint)
                .doesNotContainAnyElementsOf(RESERVED.keySet())
                .doesNotContainAnyElementsOf(ErrorCode.COMMON));
    }

    /** 컨트롤러 메서드("클래스#메서드")마다 @ApiErrors에 선언한 오류 코드 */
    private static Map<String, List<ErrorCode>> declaredErrors() throws ClassNotFoundException {
        Map<String, List<ErrorCode>> declared = new LinkedHashMap<>();
        for (Class<?> controller : controllers()) {
            for (Method method : controller.getDeclaredMethods()) {
                ApiErrors apiErrors = method.getAnnotation(ApiErrors.class);
                if (apiErrors != null) {
                    declared.put(controller.getSimpleName() + "#" + method.getName(), Arrays.asList(apiErrors.value()));
                }
            }
        }
        assertThat(declared).isNotEmpty();
        return declared;
    }

    private static Set<Class<?>> controllers() throws ClassNotFoundException {
        ClassPathScanningCandidateComponentProvider scanner = new ClassPathScanningCandidateComponentProvider(false);
        scanner.addIncludeFilter(new AnnotationTypeFilter(RestController.class));
        Set<Class<?>> controllers = new HashSet<>();
        for (BeanDefinition definition : scanner.findCandidateComponents("com.back")) {
            controllers.add(ClassUtils.forName(definition.getBeanClassName(), ApiErrorsCoverageTest.class.getClassLoader()));
        }
        return controllers;
    }
}
