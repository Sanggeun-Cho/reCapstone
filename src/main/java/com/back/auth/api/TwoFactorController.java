package com.back.auth.api;

import com.back.auth.application.TwoFactorService;
import com.back.common.error.ErrorCode;
import com.back.common.openapi.ApiErrors;
import com.back.common.openapi.ApiTags;
import com.back.common.security.AuthUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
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

    private final TwoFactorService twoFactorService;

    @Operation(summary = "2단계 인증 등록 시작", description = "호출: 로그인한 이용자 · 인증 앱에 등록할 비밀키와 주소를 준다. /enable로 코드를 확인해야 켜진다 · 정책 7.3")
    @ApiErrors({ErrorCode.TWO_FACTOR_ALREADY_ENABLED})
    @PostMapping("/setup")
    public TwoFactorDto.SetupRes setup(@AuthenticationPrincipal AuthUser user) {
        return twoFactorService.setup(user.userId());
    }

    @Operation(summary = "2단계 인증 켜기", description = "호출: 로그인한 이용자 · 인증 앱의 코드를 확인하고 복구 코드를 준다 · 정책 7.3")
    @ApiErrors({ErrorCode.TWO_FACTOR_ALREADY_ENABLED, ErrorCode.TWO_FACTOR_SETUP_REQUIRED, ErrorCode.TWO_FACTOR_CODE_MISMATCH})
    @PostMapping("/enable")
    public TwoFactorDto.RecoveryCodesRes enable(@AuthenticationPrincipal AuthUser user,
            @Valid @RequestBody TwoFactorDto.CodeReq req) {
        return twoFactorService.enable(user.userId(), req.code());
    }

    @Operation(summary = "2단계 인증 끄기", description = "호출: 로그인한 이용자 · 본인 재확인 필요 · 정책 7.3, 7.5")
    @ApiErrors({ErrorCode.TWO_FACTOR_NOT_ENABLED, ErrorCode.REAUTH_FAILED, ErrorCode.ACCOUNT_LOCKED})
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
