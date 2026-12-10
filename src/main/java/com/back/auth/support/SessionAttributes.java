package com.back.auth.support;

/**
 * 인증 기능이 세션에 두는 속성 이름.
 */
public final class SessionAttributes {

    /** 로그인한 시각. 절대 수명(정책 7.4 제2항) 계산에 쓴다 */
    public static final String AUTHENTICATED_AT = "auth.authenticatedAt";

    /** "브라우저 / 운영체제" 요약 */
    public static final String DEVICE = "auth.device";

    /**
     * 이 로그인에서 일회용 코드(또는 복구 코드)를 확인한 시각. 로그인 2단계를 통과하거나 2단계 인증을 켤 때 기록한다.
     * 운영자 기능은 이 값이 있는 세션에서만 쓴다 (정책 10.2 제3항).
     */
    public static final String MFA_VERIFIED_AT = "auth.mfaVerifiedAt";

    /** 비밀번호는 맞았고 일회용 코드를 기다리는 상태 */
    public static final String MFA_PENDING = "auth.mfaPending";

    private SessionAttributes() {
    }
}
