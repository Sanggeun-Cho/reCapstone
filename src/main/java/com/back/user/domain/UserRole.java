package com.back.user.domain;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "USER: 이용자, OPERATOR: 운영자 (운영 전용 계정, 정책 10.1)")
public enum UserRole {
    /** 가입으로 만든 이용자 계정 */
    USER,
    /** 운영 전용 계정. 그룹에 가입하지 않는다 (정책 10.1) */
    OPERATOR
}
