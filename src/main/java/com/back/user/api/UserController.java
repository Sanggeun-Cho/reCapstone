package com.back.user.api;

import com.back.auth.api.AuthDto;
import com.back.auth.web.SessionLogin;
import com.back.common.error.ErrorCode;
import com.back.common.openapi.ApiErrors;
import com.back.common.openapi.ApiTags;
import com.back.common.security.AuthUser;
import com.back.user.application.UserService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * 회원 계정. 다른 사용자를 검색하거나 목록으로 보는 API는 두지 않는다 (정책 7.7).
 */
@Tag(name = ApiTags.USER)
@RestController
@RequestMapping("/api/v1/users")
@RequiredArgsConstructor
public class UserController {

    private final UserService userService;
    private final SessionLogin sessionLogin;

    @Operation(summary = "가입", description = "호출: 누구나(로그인 전) · 인증 메일을 보내고, 이메일 인증을 마쳐야 로그인할 수 있다 · 정책 7.1")
    @ApiErrors({ErrorCode.EMAIL_DUPLICATED, ErrorCode.EMAIL_PENDING_VERIFICATION})
    @SecurityRequirements
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public UserDto.SignupRes signup(@Valid @RequestBody UserDto.SignupReq req) {
        return userService.signup(req);
    }

    @Operation(summary = "내 정보", description = "호출: 로그인한 이용자 · 정책 7.1")
    @GetMapping("/me")
    public UserDto.DetailRes getMe(@AuthenticationPrincipal AuthUser user) {
        return userService.getMe(user.userId());
    }

    @Operation(summary = "내 정보 수정", description = "호출: 로그인한 이용자 · 이름과 업무용 전화번호 · 정책 7.1, 7.7")
    @PutMapping("/me")
    public UserDto.DetailRes updateMe(@AuthenticationPrincipal AuthUser user,
            @Valid @RequestBody UserDto.UpdateReq req) {
        return userService.updateMe(user.userId(), req);
    }

    @Operation(summary = "알림 메일 설정",
            description = "호출: 로그인한 이용자 · 서명 차례·인계 만료 임박 메일을 켜고 끈다(기본 켜짐). 끄면 서비스 화면의 알림만 받는다 · "
                    + "인증·비밀번호 재설정·초대 메일은 이 설정과 관계없다 · 정책 11.3 제2항")
    @PutMapping("/me/notification-settings")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void changeNotificationSettings(@AuthenticationPrincipal AuthUser user,
            @Valid @RequestBody UserDto.NotificationSettingsReq req) {
        userService.changeNotificationSettings(user.userId(), req);
    }

    @Operation(summary = "비밀번호 변경", description = "호출: 로그인한 이용자 · 현재 비밀번호 확인 필요. 현재 기기를 뺀 세션을 종료한다 · 정책 7.6")
    @ApiErrors({ErrorCode.CURRENT_PASSWORD_MISMATCH, ErrorCode.ACCOUNT_LOCKED})
    @PutMapping("/me/password")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void changePassword(@AuthenticationPrincipal AuthUser user,
            @Valid @RequestBody UserDto.ChangePasswordReq req, HttpServletRequest request) {
        userService.changePassword(user.userId(), req, sessionLogin.currentSessionId(request));
    }

    @Operation(summary = "탈퇴", description = "호출: 로그인한 이용자(운영자는 탈퇴할 수 없다) · 본인 재확인 필요 · OWNER인 그룹이나 담당 중인 스페이스가 있으면 탈퇴할 수 없다 · 정책 7.5, 7.8, 10.1")
    @ApiErrors({ErrorCode.REAUTH_FAILED, ErrorCode.ACCOUNT_LOCKED, ErrorCode.WITHDRAWAL_BLOCKED,
            ErrorCode.OPERATOR_NOT_ALLOWED})
    @PostMapping("/me/withdrawal")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void withdraw(@AuthenticationPrincipal AuthUser user, @RequestBody AuthDto.ReauthReq req,
            HttpServletRequest request) {
        userService.withdraw(user.userId(), req.password(), req.code());
        sessionLogin.logout(request);
    }
}
