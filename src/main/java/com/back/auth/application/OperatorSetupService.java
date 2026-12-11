package com.back.auth.application;

/**
 * 추가된 운영자가 설정 링크로 비밀번호를 정한다 (정책 10.3 제2항).
 */
public interface OperatorSetupService {

    /**
     * 토큰을 한 번 쓰고, 기한 안의 인증 대기 운영자 계정에 비밀번호를 정해 활성으로 바꾼다. 로그인 잠금도 푼다.
     * 토큰이 없거나 쓰였거나 기한이 지났거나, 대상이 인증 대기 운영자가 아니면 {@code INVALID_TOKEN}.
     */
    void setup(String token, String newPassword);
}
