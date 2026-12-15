package com.back.operator.api;

import com.back.user.domain.User;
import com.back.user.domain.UserRole;
import com.back.user.domain.UserStatus;
import io.swagger.v3.oas.annotations.media.Schema;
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
            @Schema(description = "추가할 운영자의 이메일. 앞뒤 공백을 지우고 소문자로 바꿔 저장한다") @NotBlank @Email @Size(max = 254)
            String email,
            @Schema(description = "이름. 앞뒤 공백을 지운다") @NotBlank @Size(max = 50) String name,
            @Schema(description = "운영 기록에 남길 사유. 대상의 개인정보를 적지 않는다 (정책 10.4 제5항)") @NotBlank @Size(max = REASON_MAX)
            String reason,
            @Schema(description = "본인 재확인. 인증 앱 코드나 복구 코드 (정책 10.2 제5항)") @Valid ReauthCode reauth) {

        public AddReq {
            email = email == null ? null : User.normalizeEmail(email);
            name = name == null ? null : name.strip();
        }
    }

    /**
     * 운영 변경 작업의 공통 요청 (정책 10.6 제1항). {@code reauth}가 없으면 서비스가 {@code REAUTH_FAILED}로 거부한다.
     */
    public record ActionReq(
            @Schema(description = "운영 기록에 남길 사유. 이용자에게는 보이지 않는다 (정책 10.6 제8항)") @NotBlank @Size(max = REASON_MAX)
            String reason,
            @Schema(description = "본인 재확인. 인증 앱 코드나 복구 코드 (정책 10.2 제5항)") @Valid ReauthCode reauth) {
    }

    /**
     * 운영자의 담당자 변경 요청 (정책 10.6 제5항).
     *
     * @param userId 새 담당자. null이면 담당자를 비운다
     */
    public record AssigneeReq(
            @Schema(description = "새 담당자 id. null이면 비운다") Long userId,
            @Schema(description = "운영 기록에 남길 사유. 이용자에게는 보이지 않는다 (정책 10.6 제8항)") @NotBlank @Size(max = REASON_MAX)
            String reason,
            @Schema(description = "본인 재확인. 인증 앱 코드나 복구 코드 (정책 10.2 제5항)") @Valid ReauthCode reauth) {
    }

    /** 비밀번호를 정하기 전이라 {@code status}는 {@code PENDING}이다. */
    public record AddRes(long id, String email, String name, UserRole role, UserStatus status) {

        public static AddRes from(User user) {
            return new AddRes(user.getId(), user.getEmail(), user.getName(), user.getRole(), user.getStatus());
        }
    }
}
