package com.back.common.error;

import java.util.Collections;
import java.util.EnumSet;
import java.util.Set;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;

/**
 * 도메인 오류 코드. 응답 {@code ProblemDetail}의 {@code code} 속성에는 상수 이름이 들어간다.
 * <p>
 * {@code message}는 {@code detail}의 기본 사용자 문구다. 무슨 일이 일어났는지와 어떻게 하면 되는지를 쓰고,
 * 오류 코드 문자열, 예외 메시지, 내부 식별자를 넣지 않는다. 화면은 {@code code}로 분기한다.
 */
@Getter
@RequiredArgsConstructor
public enum ErrorCode {

    // 공통
    INVALID_INPUT(HttpStatus.BAD_REQUEST, "입력한 값이 올바르지 않습니다. 확인한 뒤 다시 시도해 주세요."),
    UNAUTHENTICATED(HttpStatus.UNAUTHORIZED, "로그인이 필요합니다. 로그인한 뒤 다시 시도해 주세요."),
    ACCESS_DENIED(HttpStatus.FORBIDDEN, "이 작업을 할 권한이 없습니다."),
    NOT_FOUND(HttpStatus.NOT_FOUND, "찾는 대상이 없거나 볼 수 없습니다."),
    METHOD_NOT_ALLOWED(HttpStatus.METHOD_NOT_ALLOWED, "지원하지 않는 요청 방식입니다."),
    NOT_ACCEPTABLE(HttpStatus.NOT_ACCEPTABLE, "지원하지 않는 응답 형식입니다."),
    CONFLICT(HttpStatus.CONFLICT, "다른 변경과 겹쳐 처리하지 못했습니다. 새로 고친 뒤 다시 시도해 주세요."),
    UNSUPPORTED_MEDIA_TYPE(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "지원하지 않는 요청 형식입니다."),
    INTERNAL_ERROR(HttpStatus.INTERNAL_SERVER_ERROR, "요청을 처리하지 못했습니다. 잠시 뒤 다시 시도해 주세요."),
    CSRF_INVALID(HttpStatus.FORBIDDEN, "보안 토큰이 없거나 만료되었습니다. 페이지를 새로 고친 뒤 다시 시도해 주세요."),

    // 회원·인증 (정책 제7장)
    EMAIL_DUPLICATED(HttpStatus.CONFLICT, "이미 가입된 이메일입니다. 로그인하거나 비밀번호를 재설정해 주세요."),
    EMAIL_PENDING_VERIFICATION(HttpStatus.CONFLICT, "인증을 기다리는 이메일입니다. 메일함을 확인하거나 인증 메일을 다시 받으세요."),
    EMAIL_NOT_VERIFIED(HttpStatus.FORBIDDEN, "이메일 인증을 마쳐야 로그인할 수 있습니다. 메일함의 인증 링크를 눌러 주세요."),
    INVALID_TOKEN(HttpStatus.BAD_REQUEST, "링크가 유효하지 않거나 만료되었습니다. 메일을 다시 받아 주세요."),
    INVALID_CREDENTIALS(HttpStatus.UNAUTHORIZED, "이메일 또는 비밀번호가 올바르지 않습니다."),
    ACCOUNT_LOCKED(HttpStatus.LOCKED, "로그인에 여러 번 실패해 계정이 잠겼습니다. 잠시 뒤 다시 시도하거나 비밀번호를 재설정해 주세요."),
    INVALID_MFA_CODE(HttpStatus.UNAUTHORIZED, "인증 코드가 올바르지 않습니다. 인증 앱의 코드나 복구 코드를 다시 확인해 주세요."),
    MFA_SESSION_EXPIRED(HttpStatus.UNAUTHORIZED, "인증 시간이 지났습니다. 다시 로그인하세요."),
    REAUTH_FAILED(HttpStatus.BAD_REQUEST, "본인 확인에 실패했습니다. 비밀번호나 인증 코드를 다시 확인해 주세요."),
    CURRENT_PASSWORD_MISMATCH(HttpStatus.BAD_REQUEST, "현재 비밀번호가 올바르지 않습니다."),
    TWO_FACTOR_ALREADY_ENABLED(HttpStatus.CONFLICT, "2단계 인증이 이미 켜져 있습니다."),
    TWO_FACTOR_NOT_ENABLED(HttpStatus.CONFLICT, "2단계 인증이 켜져 있지 않습니다."),
    TWO_FACTOR_SETUP_REQUIRED(HttpStatus.CONFLICT, "2단계 인증 등록을 먼저 시작하세요."),
    TWO_FACTOR_CODE_MISMATCH(HttpStatus.BAD_REQUEST, "인증 앱의 코드가 올바르지 않습니다."),
    WITHDRAWAL_BLOCKED(HttpStatus.CONFLICT, "지금은 탈퇴할 수 없습니다. OWNER인 그룹은 양도하고, 담당 중인 스페이스는 넘긴 뒤 다시 시도해 주세요."),

    // 그룹·스페이스 (정책 제2장, 제3장)
    NOT_GROUP_MEMBER(HttpStatus.BAD_REQUEST, "그룹 멤버만 지정할 수 있습니다."),
    ALREADY_GROUP_MEMBER(HttpStatus.CONFLICT, "이미 그룹 멤버입니다."),
    OWNER_MUST_TRANSFER(HttpStatus.CONFLICT, "OWNER는 먼저 다른 멤버에게 양도해야 합니다."),
    MEMBER_HAS_RESPONSIBILITY(HttpStatus.CONFLICT, "담당 중인 스페이스나 진행 중인 인계가 있는 멤버입니다. 담당을 넘기거나 인계를 마친 뒤 다시 시도해 주세요."),
    HANDOVER_IN_PROGRESS(HttpStatus.CONFLICT, "인계가 진행 중이라 변경할 수 없습니다. 인계가 끝나거나 취소된 뒤 다시 시도해 주세요."),
    ASSIGNEE_ALREADY_SET(HttpStatus.CONFLICT, "이미 담당자가 있습니다. 담당자를 바꾸려면 인계나 긴급 재지정을 하세요."),
    GROUP_NAME_MISMATCH(HttpStatus.BAD_REQUEST, "그룹 이름이 일치하지 않습니다. 삭제하려면 그룹 이름을 정확히 입력해 주세요."),
    INVITATION_NOT_PENDING(HttpStatus.CONFLICT, "이미 처리되었거나 취소된 초대입니다."),
    DELETION_REQUEST_EXISTS(HttpStatus.CONFLICT, "대기 중인 삭제 요청이 이미 있습니다."),
    DELETION_REQUEST_NOT_PENDING(HttpStatus.CONFLICT, "대기 중인 삭제 요청이 없습니다."),
    SELF_APPROVAL_NOT_ALLOWED(HttpStatus.CONFLICT, "요청한 사람은 스스로 승인하거나 거절할 수 없습니다."),

    // 파일·폴더 (정책 제8장)
    FILE_TOO_LARGE(HttpStatus.CONTENT_TOO_LARGE, "파일은 1개당 200MB, 한 번에 모두 합해 500MB까지 올릴 수 있습니다."),
    TOO_MANY_FILES(HttpStatus.BAD_REQUEST, "한 번에 20개까지 올릴 수 있습니다."),
    NAME_CONFLICT(HttpStatus.CONFLICT, "같은 폴더에 같은 이름이 있습니다. 다른 이름을 써 주세요."),
    INVALID_ITEM_NAME(HttpStatus.BAD_REQUEST, "쓸 수 없는 이름입니다. 다른 이름을 입력해 주세요."),
    FOLDER_DEPTH_EXCEEDED(HttpStatus.BAD_REQUEST, "폴더는 10단계까지 만들 수 있습니다."),
    INVALID_MOVE_TARGET(HttpStatus.BAD_REQUEST, "그 위치로 옮길 수 없습니다. 다른 폴더를 골라 주세요."),
    INLINE_NOT_ALLOWED(HttpStatus.BAD_REQUEST, "바로 열 수 없는 파일입니다. 내려받아서 보세요."),
    STORAGE_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "파일 저장소를 쓸 수 없습니다. 잠시 뒤 다시 시도하세요."),
    TRASH_NOT_EMPTY(HttpStatus.CONFLICT, "휴지통을 비워야 인계를 시작할 수 있습니다.");

    /**
     * 엔드포인트마다 선언하지 않는 공통 오류. OpenAPI 문서에는 모든 엔드포인트에 자동으로 붙거나(400·401·403·404·500, CSRF),
     * 프레임워크가 만드는 응답(405, 406, 409, 415)이라 따로 적지 않는다.
     */
    public static final Set<ErrorCode> COMMON = Collections.unmodifiableSet(EnumSet.of(
            INVALID_INPUT, UNAUTHENTICATED, ACCESS_DENIED, NOT_FOUND, METHOD_NOT_ALLOWED, NOT_ACCEPTABLE, CONFLICT,
            UNSUPPORTED_MEDIA_TYPE, INTERNAL_ERROR, CSRF_INVALID));

    private final HttpStatus status;
    private final String message;

    /**
     * 프레임워크가 던진 예외처럼 도메인 코드가 없는 응답에 붙일 공통 코드를 고른다.
     * 공통 코드에서만 고른다. 도메인 코드(예: 503 STORAGE_UNAVAILABLE)를 고르면 관계없는 원인의 문구가 사용자에게 나가기 때문이다.
     */
    public static ErrorCode fromStatus(int status) {
        for (ErrorCode code : COMMON) {
            if (code.status.value() == status) {
                return code;
            }
        }
        return status < 500 ? INVALID_INPUT : INTERNAL_ERROR;
    }
}
