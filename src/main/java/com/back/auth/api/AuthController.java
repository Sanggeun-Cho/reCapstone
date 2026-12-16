package com.back.auth.api;

import com.back.auth.application.AuthService;
import com.back.auth.application.EmailVerificationService;
import com.back.auth.application.OperatorSetupService;
import com.back.auth.application.PasswordResetService;
import com.back.auth.web.SessionLogin;
import com.back.common.error.ErrorCode;
import com.back.common.openapi.ApiErrors;
import com.back.common.openapi.ApiTags;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = ApiTags.AUTH)
@RestController
@RequestMapping("/api/v1/auth")
@RequiredArgsConstructor
public class AuthController {

    static final String CSRF_COOKIE = "XSRF-TOKEN";

    private final AuthService authService;
    private final EmailVerificationService emailVerificationService;
    private final PasswordResetService passwordResetService;
    private final OperatorSetupService operatorSetupService;
    private final SessionLogin sessionLogin;

    /**
     * CSRF 토큰 쿠키를 발급한다. 토큰을 읽는 순간 저장소가 쿠키를 내려보낸다.
     */
    @Operation(summary = "CSRF 토큰 발급", description = "호출: 누구나(로그인 전) · XSRF-TOKEN 쿠키를 내려 준다. 상태를 바꾸는 요청에는 이 값을 X-XSRF-TOKEN 헤더로 보낸다")
    @SecurityRequirements
    @GetMapping("/csrf")
    public AuthDto.CsrfRes csrf(@Parameter(hidden = true) CsrfToken csrfToken) {
        csrfToken.getToken();
        return new AuthDto.CsrfRes(csrfToken.getHeaderName(), CSRF_COOKIE);
    }

    @Operation(summary = "로그인", description = "호출: 누구나(로그인 전) · 2단계 인증을 켠 이용자는 mfaRequired가 true이고, 이어서 /login/mfa를 호출한다 · 2단계 인증을 켜지 않은 운영자는 twoFactorSetupRequired가 true이고, 등록하기 전에는 등록·내 정보 조회·로그아웃만 쓸 수 있다 · 연속 5회 실패하면 15분 잠긴다 · 정책 7.2")
    @ApiErrors({ErrorCode.INVALID_CREDENTIALS, ErrorCode.ACCOUNT_LOCKED, ErrorCode.EMAIL_NOT_VERIFIED,
            ErrorCode.ACCOUNT_SUSPENDED})
    @SecurityRequirements
    @PostMapping("/login")
    public AuthDto.LoginRes login(@Valid @RequestBody AuthDto.LoginReq req,
            HttpServletRequest request, HttpServletResponse response) {
        AuthService.LoginResult result = authService.login(req.email(), req.password());
        if (result.mfaRequired()) {
            sessionLogin.startMfa(result.userId(), request);
            return AuthDto.LoginRes.mfaPending();
        }
        sessionLogin.establish(result.userId(), result.user().role(), false, request, response);
        return AuthDto.LoginRes.completed(result.user(), result.twoFactorSetupRequired());
    }

    @Operation(summary = "로그인 2단계 인증", description = "호출: 비밀번호 확인을 마친 이용자(같은 세션) · 인증 앱 코드나 복구 코드 · 정책 7.2, 7.3")
    @ApiErrors({ErrorCode.MFA_SESSION_EXPIRED, ErrorCode.INVALID_MFA_CODE, ErrorCode.ACCOUNT_LOCKED,
            ErrorCode.ACCOUNT_SUSPENDED})
    @SecurityRequirements
    @PostMapping("/login/mfa")
    public AuthDto.LoginRes loginMfa(@Valid @RequestBody AuthDto.MfaReq req,
            HttpServletRequest request, HttpServletResponse response) {
        long userId = sessionLogin.pendingMfaUser(request);
        AuthDto.UserSummary user = authService.completeMfa(userId, req.code());
        sessionLogin.establish(userId, user.role(), true, request, response);
        return AuthDto.LoginRes.completed(user, false);
    }

    @Operation(summary = "로그아웃", description = "호출: 로그인한 이용자 · 현재 세션을 종료한다 · 정책 7.4")
    @PostMapping("/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void logout(HttpServletRequest request) {
        sessionLogin.logout(request);
    }

    @Operation(summary = "이메일 인증", description = "호출: 누구나(로그인 전) · 가입 메일의 토큰으로 계정을 활성화한다 · 정책 7.1")
    @ApiErrors({ErrorCode.INVALID_TOKEN})
    @SecurityRequirements
    @PostMapping("/email-verification")
    public AuthDto.EmailVerificationRes verifyEmail(@Valid @RequestBody AuthDto.EmailVerificationReq req) {
        return emailVerificationService.verify(req.token());
    }

    @Operation(summary = "인증 메일 다시 받기", description = "호출: 누구나(로그인 전) · 가입 여부가 드러나지 않도록 항상 202로 답한다 · 정책 7.1")
    @SecurityRequirements
    @PostMapping("/email-verification/resend")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public void resendVerification(@Valid @RequestBody AuthDto.EmailReq req) {
        emailVerificationService.resend(req.email());
    }

    @Operation(summary = "비밀번호 재설정 메일 요청", description = "호출: 누구나(로그인 전) · 가입 여부가 드러나지 않도록 항상 202로 답한다 · 정책 7.6")
    @SecurityRequirements
    @PostMapping("/password-reset")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public void requestPasswordReset(@Valid @RequestBody AuthDto.EmailReq req) {
        passwordResetService.request(req.email());
    }

    @Operation(summary = "운영자 비밀번호 설정", description = "호출: 누구나(로그인 전) · 운영자 추가 메일의 토큰으로 비밀번호를 정하고 계정을 활성화한다. 로그인 잠금을 푼다 · 링크는 24시간 동안 한 번만 쓸 수 있다 · 정책 10.3")
    @ApiErrors({ErrorCode.INVALID_TOKEN})
    @SecurityRequirements
    @PostMapping("/operator-setup")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void setupOperator(@Valid @RequestBody AuthDto.OperatorSetupReq req) {
        operatorSetupService.setup(req.token(), req.newPassword());
    }

    @Operation(summary = "비밀번호 재설정", description = "호출: 누구나(로그인 전) · 메일의 토큰으로 새 비밀번호를 정한다. 모든 세션을 종료하고 로그인 잠금을 푼다 · 정책 7.6")
    @ApiErrors({ErrorCode.INVALID_TOKEN})
    @SecurityRequirements
    @PostMapping("/password-reset/confirm")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void confirmPasswordReset(@Valid @RequestBody AuthDto.PasswordResetConfirmReq req) {
        passwordResetService.confirm(req.token(), req.newPassword());
    }
}
