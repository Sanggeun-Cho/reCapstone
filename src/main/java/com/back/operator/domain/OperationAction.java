package com.back.operator.domain;

/**
 * 운영 기록의 작업 종류 (정책 10.4). 값을 늘리면 {@code operation_log.action}의 CHECK도 새 V 파일로 바꾼다.
 */
public enum OperationAction {
    /** 첫 실행 때 서버 설정으로 운영자 계정을 만듦 (정책 10.1 제2항) */
    OPERATOR_BOOTSTRAPPED,
    /** 운영자가 운영자 계정을 추가함 (정책 10.3) */
    OPERATOR_ADDED,
    /** 보관 중인 그룹을 복구함 (정책 10.6 제2항) */
    GROUP_RESTORED,
    /** 보관 중인 스페이스를 복구함 (정책 10.6 제3항) */
    SPACE_RESTORED,
    /** 진행 중인 인계를 취소함 (정책 10.6 제4항) */
    HANDOVER_CANCELLED,
    /** 스페이스 담당자를 지정하거나 비움 (정책 10.6 제5항) */
    ASSIGNEE_CHANGED,
    /** 2단계 인증을 초기화함 (정책 10.6 제6항) */
    TWO_FACTOR_RESET,
    /** 계정을 정지함 (정책 10.7) */
    USER_SUSPENDED,
    /** 계정 정지를 해제함 (정책 10.7) */
    USER_UNSUSPENDED
}
