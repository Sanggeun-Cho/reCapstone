package com.back.operator.application;

/**
 * 첫 실행 때 운영자 계정 만들기 (정책 10.1 제2항).
 */
public interface OperatorBootstrapService {

    /**
     * 활성 운영자가 하나도 없고 이메일·비밀번호가 모두 있으면 운영자 하나를 만든다. 이미 있으면 아무것도 하지 않는다.
     * 값이 규칙에 어긋나거나 이메일을 다른 계정이 쓰고 있으면 {@link IllegalStateException}으로 기동을 멈춘다.
     */
    void bootstrap(Settings settings);

    /** 서버 설정 값. 비밀번호를 담으므로 {@code toString}에 값을 드러내지 않는다. */
    record Settings(String email, String password, String name) {

        @Override
        public String toString() {
            return "Settings[email=" + (email == null ? "null" : "***") + ", password=***, name=" + name + "]";
        }
    }
}
