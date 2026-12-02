package com.back.user.domain;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "PENDING: 가입했지만 이메일 인증 전, ACTIVE: 이용 가능 (정책 7.1)")
public enum UserStatus {
    /** 가입했지만 이메일 인증을 마치지 않음 (정책 7.1) */
    PENDING,
    ACTIVE
}
