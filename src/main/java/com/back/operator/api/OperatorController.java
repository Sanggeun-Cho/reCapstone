package com.back.operator.api;

import com.back.common.error.ErrorCode;
import com.back.common.openapi.ApiErrors;
import com.back.common.openapi.ApiTags;
import com.back.common.security.AuthUser;
import com.back.operator.application.OperatorService;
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

@Tag(name = ApiTags.OPERATOR)
@RestController
@RequestMapping("/api/v1/operator")
@RequiredArgsConstructor
public class OperatorController {

    private final OperatorService operatorService;

    @Operation(summary = "운영자 추가", description = "호출: 운영자(2단계 인증 확인을 마친 세션) · 본인 재확인 필요 · "
            + "추가한 이메일로 비밀번호 설정 링크(24시간, 한 번)를 보내고 운영 기록을 남긴다 · "
            + "비밀번호를 정하기 전의 운영자를 같은 이메일로 다시 추가하면 이전 계정을 치우고 새로 만든다 · 정책 10.3")
    @ApiErrors({ErrorCode.OPERATOR_TWO_FACTOR_REQUIRED, ErrorCode.REAUTH_FAILED, ErrorCode.ACCOUNT_LOCKED,
            ErrorCode.OPERATOR_EMAIL_IN_USE})
    @PostMapping("/operators")
    @ResponseStatus(HttpStatus.CREATED)
    public OperatorDto.AddRes add(@AuthenticationPrincipal AuthUser user, @Valid @RequestBody OperatorDto.AddReq req) {
        return operatorService.add(user.userId(), req);
    }
}
