package com.back.common.error;

/**
 * 오류 응답({@code ProblemDetail})에 붙는 추가 속성 이름. 응답을 만드는 쪽과 OpenAPI 문서가 같은 이름을 쓰도록 한곳에 둔다.
 */
public final class ProblemProperties {

    /** 잠금이 풀리는 시각, ISO-8601 UTC (ACCOUNT_LOCKED) */
    public static final String UNLOCK_AT = "unlockAt";

    /** 탈퇴를 막는 이유 목록 (WITHDRAWAL_BLOCKED) */
    public static final String REASONS = "reasons";

    /** 올리지 못한 파일과 이유 (업로드가 한 건도 성공하지 못했을 때) */
    public static final String FAILED = "failed";

    /** 같은 이름이 있어 건너뛴 파일 이름 (업로드가 한 건도 성공하지 못했을 때) */
    public static final String SKIPPED = "skipped";

    /** 형식에 맞지 않는 항목 {path, reason, message} 목록 (INVALID_HANDOVER_DOCUMENT). 입력 검증 오류와 같은 이름을 쓴다 */
    public static final String ERRORS = "errors";

    /** 확인 없이 사라지게 되는 내용 있는 모듈 (MODULE_DELETE_UNCONFIRMED) */
    public static final String MODULES = "modules";

    /** 인계를 시작할 수 없게 한 시작 전 확인 결과 (HANDOVER_NOT_READY, 정책 9.4) */
    public static final String READINESS = "readiness";

    private ProblemProperties() {
    }
}
