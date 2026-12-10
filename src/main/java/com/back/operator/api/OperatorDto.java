package com.back.operator.api;

import com.back.user.domain.UserRole;
import com.back.user.domain.UserStatus;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public final class OperatorDto {

    /** 운영 기록 사유의 최대 길이 (operation_log.reason) */
    public static final int REASON_MAX = 500;

    private OperatorDto() {
    }

    /**
     * 운영자의 본인 재확인 값. 운영자는 2단계 인증이 켜져 있으므로 일회용 코드(또는 복구 코드)만 받는다 (정책 10.2 제5항).
     */
    public record ReauthCode(String code) {
    }

    /**
     * @param reauth 없으면 서비스가 {@code REAUTH_FAILED}로 거부한다(실패 횟수에는 넣지 않는다)
     */
    public record AddReq(
            @NotBlank @Email @Size(max = 254) String email,
            @NotBlank @Size(max = 50) String name,
            @NotBlank @Size(max = REASON_MAX) String reason,
            @Valid ReauthCode reauth) {
    }

    public record AddRes(long id, String email, String name, UserRole role, UserStatus status) {
    }
}
