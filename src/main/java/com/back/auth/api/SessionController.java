package com.back.auth.api;

import com.back.auth.application.SessionService;
import com.back.auth.web.SessionLogin;
import com.back.common.openapi.ApiTags;
import com.back.common.security.AuthUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = ApiTags.AUTH)
@RestController
@RequestMapping("/api/v1/auth/sessions")
@RequiredArgsConstructor
public class SessionController {

    private final SessionService sessionService;
    private final SessionLogin sessionLogin;

    @Operation(summary = "내 세션 목록", description = "호출: 로그인한 이용자(본인 세션만) · 정책 7.4")
    @GetMapping
    public List<SessionDto.DetailRes> list(@AuthenticationPrincipal AuthUser user, HttpServletRequest request) {
        return sessionService.list(user.userId(), sessionLogin.currentSessionId(request));
    }

    @Operation(summary = "세션 하나 종료", description = "호출: 로그인한 이용자(본인 세션만) · 현재 세션을 고르면 로그아웃된다 · 정책 7.4")
    @DeleteMapping("/{sessionId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void revoke(@AuthenticationPrincipal AuthUser user, @PathVariable String sessionId,
            HttpServletRequest request) {
        if (sessionService.revoke(user.userId(), sessionId, sessionLogin.currentSessionId(request))) {
            sessionLogin.logout(request);
        }
    }

    /** 현재 기기를 뺀 나머지 세션을 모두 종료한다. */
    @Operation(summary = "다른 기기의 세션 모두 종료", description = "호출: 로그인한 이용자 · 현재 기기를 뺀 나머지 세션을 종료한다 · 정책 7.4")
    @DeleteMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void revokeOthers(@AuthenticationPrincipal AuthUser user, HttpServletRequest request) {
        sessionService.revokeOthers(user.userId(), sessionLogin.currentSessionId(request));
    }
}
