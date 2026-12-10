package com.back.operator.domain;

/**
 * 운영 기록의 작업 종류 (정책 10.4). 값을 늘리면 {@code operation_log.action}의 CHECK도 새 V 파일로 바꾼다.
 */
public enum OperationAction {
    /** 첫 실행 때 서버 설정으로 운영자 계정을 만듦 (정책 10.1 제2항) */
    OPERATOR_BOOTSTRAPPED,
    /** 운영자가 운영자 계정을 추가함 (정책 10.3) */
    OPERATOR_ADDED
}
