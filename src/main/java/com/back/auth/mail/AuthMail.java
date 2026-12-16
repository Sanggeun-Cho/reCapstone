package com.back.auth.mail;

/**
 * 커밋 이후에 보낼 인증 메일. 트랜잭션 안에서 발행하고 {@link AuthMailSender}가 받는다.
 */
public sealed interface AuthMail {

    String to();

    record EmailVerification(String to, String token) implements AuthMail {
    }

    record PasswordReset(String to, String token) implements AuthMail {
    }

    /** 추가된 운영자의 비밀번호 설정 링크 (정책 10.3 제2항) */
    record OperatorSetup(String to, String token) implements AuthMail {
    }

    /**
     * 운영자가 2단계 인증을 초기화했다는 보안 안내 (정책 10.7 제6항). 링크가 없다.
     * 알림 메일 설정이나 정지와 관계없이 보낸다.
     */
    record TwoFactorResetNotice(String to) implements AuthMail {
    }
}
