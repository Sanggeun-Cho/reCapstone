package com.back.auth.api;

import com.back.auth.application.SessionService;
import com.back.auth.application.TwoFactorService;
import com.back.auth.web.SessionLogin;
import com.back.common.error.ErrorCode;
import com.back.common.openapi.ApiErrors;
import com.back.common.openapi.ApiTags;
import com.back.common.security.AuthUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = ApiTags.AUTH)
@RestController
@RequestMapping("/api/v1/users/me/2fa")
@RequiredArgsConstructor
public class TwoFactorController {

    private static final String OPERATOR_ROLE = "OPERATOR";

    private final TwoFactorService twoFactorService;
    private final SessionService sessionService;
    private final SessionLogin sessionLogin;

    @Operation(summary = "2단계 인증 등록 시작", description = "호출: 로그인한 이용자 · 인증 앱에 등록할 비밀키와 주소를 준다. /enable로 코드를 확인해야 켜진다 · 정책 7.3")
    @ApiErrors({ErrorCode.TWO_FACTOR_ALREADY_ENABLED})
    @PostMapping("/setup")
    public TwoFactorDto.SetupRes setup(@AuthenticationPrincipal AuthUser user) {
        return twoFactorService.setup(user.userId());
    }

    @Operation(summary = "2단계 인증 켜기", description = "호출: 로그인한 이용자 · 인증 앱의 코드를 확인하고 복구 코드를 준다 · "
            + "운영자는 세션 ID가 바뀌고(새 세션 쿠키) 다른 기기의 세션이 모두 끊기며, 이 세션으로 운영자 기능을 쓸 수 있다 · 정책 7.3, 10.2")
    @ApiErrors({ErrorCode.TWO_FACTOR_ALREADY_ENABLED, ErrorCode.TWO_FACTOR_SETUP_REQUIRED, ErrorCode.TWO_FACTOR_CODE_MISMATCH})
    @PostMapping("/enable")
    public TwoFactorDto.RecoveryCodesRes enable(@AuthenticationPrincipal AuthUser user,
            @Valid @RequestBody TwoFactorDto.CodeReq req, HttpServletRequest request) {
        TwoFactorDto.RecoveryCodesRes res = twoFactorService.enable(user.userId(), req.code());
        // 운영자: 등록하며 확인한 코드를 이 로그인의 확인으로 인정한다. 인증 수준이 바뀌므로 세션 ID를 새로 만들고
        // 다른 세션은 끊는다 (정책 10.2 제3항·제4항). 이용자는 권한이 바뀌지 않으므로 세션을 그대로 둔다.
        // 세션 저장소는 요청이 끝날 때 새 ID를 반영하므로, 다른 세션을 지금 ID 기준으로 먼저 끊고 ID를 바꾼다
        if (request.isUserInRole(OPERATOR_ROLE)) {
            sessionService.revokeOthers(user.userId(), sessionLogin.currentSessionId(request));
            sessionLogin.markMfaVerified(request);
        }
        return res;
    }

    @Operation(summary = "2단계 인증 끄기", description = "호출: 로그인한 이용자(운영자는 끌 수 없다) · 본인 재확인 필요 · 정책 7.3, 7.5, 10.2")
    @ApiErrors({ErrorCode.TWO_FACTOR_NOT_ENABLED, ErrorCode.REAUTH_FAILED, ErrorCode.ACCOUNT_LOCKED,
            ErrorCode.OPERATOR_NOT_ALLOWED})
    @PostMapping("/disable")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void disable(@AuthenticationPrincipal AuthUser user, @Valid @RequestBody TwoFactorDto.DisableReq req) {
        twoFactorService.disable(user.userId(), req.password(), req.code());
    }

    @Operation(summary = "복구 코드 다시 만들기", description = "호출: 로그인한 이용자 · 인증 앱 코드로 확인하고, 이전 복구 코드는 쓸 수 없게 된다 · 정책 7.3")
    @ApiErrors({ErrorCode.TWO_FACTOR_NOT_ENABLED, ErrorCode.REAUTH_FAILED, ErrorCode.ACCOUNT_LOCKED})
    @PostMapping("/recovery-codes")
    public TwoFactorDto.RecoveryCodesRes regenerateRecoveryCodes(@AuthenticationPrincipal AuthUser user,
            @Valid @RequestBody TwoFactorDto.CodeReq req) {
        return twoFactorService.regenerateRecoveryCodes(user.userId(), req.code());
    }
}
