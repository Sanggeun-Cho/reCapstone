package com.back.auth.web;

import com.back.auth.AuthProperties;
import com.back.auth.support.SessionAttributes;
import com.back.auth.support.UserAgentSummary;
import com.back.common.error.BusinessException;
import com.back.common.error.ErrorCode;
import com.back.common.security.AuthUser;
import com.back.user.domain.UserRole;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.io.Serial;
import java.io.Serializable;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.session.FindByIndexNameSessionRepository;
import org.springframework.stereotype.Component;

/**
 * 로그인 결과를 HTTP 세션에 반영한다. 세션 ID는 인증 상태가 바뀔 때마다 새로 만든다 (세션 고정 방지).
 */
@Component
@RequiredArgsConstructor
public class SessionLogin {

    /** 운영자 세션의 권한 이름. {@code hasRole("OPERATOR")}와 맞는다 */
    public static final String OPERATOR_AUTHORITY = "ROLE_OPERATOR";

    private final SecurityContextRepository securityContextRepository;
    private final AuthProperties properties;
    private final Clock clock;

    /**
     * 비밀번호는 맞았고 일회용 코드를 기다리는 상태로 둔다. 이 상태로는 보호된 API를 쓸 수 없다.
     */
    public void startMfa(long userId, HttpServletRequest request) {
        HttpSession session = renewSession(request);
        // 같은 쿠키로 다시 로그인하면 이전 로그인의 흔적이 남지 않게 한다 (세션 ID만 바꾸면 속성이 남는다).
        // 인증과 확인 표시, 사용자 색인(세션 목록·일괄 종료 대상), 절대 수명의 기준 시각, 기기 정보를 지운다
        session.removeAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY);
        session.removeAttribute(SessionAttributes.MFA_VERIFIED_AT);
        session.removeAttribute(FindByIndexNameSessionRepository.PRINCIPAL_NAME_INDEX_NAME);
        session.removeAttribute(SessionAttributes.AUTHENTICATED_AT);
        session.removeAttribute(SessionAttributes.DEVICE);
        SecurityContextHolder.clearContext();
        session.setAttribute(SessionAttributes.MFA_PENDING,
                new MfaPending(userId, clock.instant().plus(properties.mfaPendingTtl())));
    }

    /**
     * 일회용 코드를 기다리는 사용자 id. 없거나 기한이 지났으면 {@code MFA_SESSION_EXPIRED}.
     */
    public long pendingMfaUser(HttpServletRequest request) {
        HttpSession session = request.getSession(false);
        if (session != null && session.getAttribute(SessionAttributes.MFA_PENDING) instanceof MfaPending pending) {
            if (clock.instant().isBefore(pending.expiresAt())) {
                return pending.userId();
            }
            session.removeAttribute(SessionAttributes.MFA_PENDING);
        }
        throw new BusinessException(ErrorCode.MFA_SESSION_EXPIRED);
    }

    /**
     * 로그인을 마친다.
     *
     * @param role        운영자 세션에는 {@code ROLE_OPERATOR} 권한을 넣는다. 역할은 바뀌지 않으므로 세션에 둬도 어긋나지 않는다
     *                    (운영자 API는 DB로 다시 확인한다, {@code OperatorGuard})
     * @param mfaVerified 이 로그인에서 일회용 코드를 확인했는지. 이전 세션의 확인 표시는 언제나 지운다
     */
    public void establish(long userId, UserRole role, boolean mfaVerified, HttpServletRequest request,
            HttpServletResponse response) {
        HttpSession session = renewSession(request);
        session.removeAttribute(SessionAttributes.MFA_PENDING);
        session.removeAttribute(SessionAttributes.MFA_VERIFIED_AT);

        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(
                new AuthUser(userId), null, authorities(role)));
        SecurityContextHolder.setContext(context);
        securityContextRepository.saveContext(context, request, response);

        session.setAttribute(FindByIndexNameSessionRepository.PRINCIPAL_NAME_INDEX_NAME, String.valueOf(userId));
        session.setAttribute(SessionAttributes.DEVICE, UserAgentSummary.of(request.getHeader(HttpHeaders.USER_AGENT)));
        session.setAttribute(SessionAttributes.AUTHENTICATED_AT, clock.instant());
        if (mfaVerified) {
            session.setAttribute(SessionAttributes.MFA_VERIFIED_AT, clock.instant());
        }
    }

    /**
     * 로그인한 세션에서 2단계 인증을 켰을 때 그 확인을 이 로그인의 확인으로 인정한다 (정책 10.2 제3항).
     * 인증 수준이 바뀌므로 세션 ID를 새로 만든다.
     */
    public void markMfaVerified(HttpServletRequest request) {
        HttpSession session = renewSession(request);
        session.setAttribute(SessionAttributes.MFA_VERIFIED_AT, clock.instant());
    }

    /** 이 로그인에서 일회용 코드를 확인했는지 */
    public static boolean isMfaVerified(HttpServletRequest request) {
        HttpSession session = request.getSession(false);
        return session != null && session.getAttribute(SessionAttributes.MFA_VERIFIED_AT) != null;
    }

    private static List<GrantedAuthority> authorities(UserRole role) {
        return role == UserRole.OPERATOR ? List.of(new SimpleGrantedAuthority(OPERATOR_AUTHORITY)) : List.of();
    }

    /** 현재 세션을 끝낸다. 저장소에서 지우고 쿠키도 만료시킨다. */
    public void logout(HttpServletRequest request) {
        HttpSession session = request.getSession(false);
        if (session != null) {
            session.invalidate();
        }
        SecurityContextHolder.clearContext();
    }

    public String currentSessionId(HttpServletRequest request) {
        HttpSession session = request.getSession(false);
        return session == null ? null : session.getId();
    }

    private static HttpSession renewSession(HttpServletRequest request) {
        HttpSession session = request.getSession();
        request.changeSessionId();
        return session;
    }

    record MfaPending(long userId, Instant expiresAt) implements Serializable {

        @Serial
        private static final long serialVersionUID = 1L;
    }
}
