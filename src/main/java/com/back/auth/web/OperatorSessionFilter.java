package com.back.auth.web;

import com.back.common.error.BusinessException;
import com.back.common.error.ErrorCode;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;
import org.springframework.http.HttpMethod;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.servlet.HandlerExceptionResolver;

/**
 * 운영자 세션이 쓸 수 있는 기능을 허용 목록으로 제한한다 (정책 10.1 제4항, 10.2 제2항).
 * <ol>
 *   <li>이 로그인에서 일회용 코드를 확인하지 않은 운영자 세션은 등록에 필요한 기능만 쓴다. 그 밖은 {@code OPERATOR_TWO_FACTOR_REQUIRED}.</li>
 *   <li>확인한 세션도 허용 목록 밖은 {@code OPERATOR_NOT_ALLOWED}. 새 기능을 만들어도 운영자에게는 저절로 막힌다.</li>
 * </ol>
 * 경로는 HTTP 메서드와 정확한 경로로 맞춘다(끝 슬래시도 다른 경로다). 인가 필터 뒤에 두어 CSRF·절대 수명·인증 검사가 먼저 끝난다.
 * 이용자 세션과 로그인하지 않은 요청은 그대로 지나간다. 빈으로 등록하지 않는다 (서블릿 필터로 중복 등록되지 않게).
 */
public class OperatorSessionFilter extends OncePerRequestFilter {

    private static final PathPatternRequestMatcher.Builder PATH = PathPatternRequestMatcher.withDefaults();

    /** 2단계 인증 등록 전에도 쓸 수 있는 기능 */
    private static final List<RequestMatcher> ENROLLMENT = List.of(
            PATH.matcher(HttpMethod.POST, "/api/v1/auth/logout"),
            PATH.matcher(HttpMethod.GET, "/api/v1/users/me"),
            PATH.matcher(HttpMethod.POST, "/api/v1/users/me/2fa/setup"),
            PATH.matcher(HttpMethod.POST, "/api/v1/users/me/2fa/enable"));

    /** 확인을 마친 운영자 세션이 쓸 수 있는 기능 */
    private static final List<RequestMatcher> OPERATOR = List.of(
            PATH.matcher(HttpMethod.POST, "/api/v1/auth/logout"),
            PATH.matcher(HttpMethod.GET, "/api/v1/auth/sessions"),
            PATH.matcher(HttpMethod.DELETE, "/api/v1/auth/sessions"),
            PATH.matcher(HttpMethod.DELETE, "/api/v1/auth/sessions/{sessionId}"),
            PATH.matcher(HttpMethod.GET, "/api/v1/users/me"),
            PATH.matcher(HttpMethod.PUT, "/api/v1/users/me"),
            PATH.matcher(HttpMethod.PUT, "/api/v1/users/me/password"),
            PATH.matcher(HttpMethod.POST, "/api/v1/users/me/2fa/setup"),
            PATH.matcher(HttpMethod.POST, "/api/v1/users/me/2fa/enable"),
            PATH.matcher(HttpMethod.POST, "/api/v1/users/me/2fa/recovery-codes"),
            PATH.matcher("/api/v1/operator/**"));

    private final List<RequestMatcher> publicPaths;
    private final HandlerExceptionResolver exceptionResolver;

    /**
     * @param publicPaths 로그인 없이 쓰는 경로. 로그인한 운영자도 그대로 쓴다(예: 같은 쿠키로 다시 로그인, CSRF 토큰 발급)
     */
    public OperatorSessionFilter(List<RequestMatcher> publicPaths, HandlerExceptionResolver exceptionResolver) {
        this.publicPaths = List.copyOf(publicPaths);
        this.exceptionResolver = exceptionResolver;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {
        ErrorCode denied = isOperator() && !matches(publicPaths, request) ? check(request) : null;
        if (denied != null) {
            exceptionResolver.resolveException(request, response, null, new BusinessException(denied));
            return;
        }
        filterChain.doFilter(request, response);
    }

    private static ErrorCode check(HttpServletRequest request) {
        if (!SessionLogin.isMfaVerified(request)) {
            return matches(ENROLLMENT, request) ? null : ErrorCode.OPERATOR_TWO_FACTOR_REQUIRED;
        }
        return matches(OPERATOR, request) ? null : ErrorCode.OPERATOR_NOT_ALLOWED;
    }

    private static boolean isOperator() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        return authentication != null && authentication.isAuthenticated() && authentication.getAuthorities().stream()
                .anyMatch(authority -> SessionLogin.OPERATOR_AUTHORITY.equals(authority.getAuthority()));
    }

    private static boolean matches(List<RequestMatcher> matchers, HttpServletRequest request) {
        return matchers.stream().anyMatch(matcher -> matcher.matches(request));
    }
}
