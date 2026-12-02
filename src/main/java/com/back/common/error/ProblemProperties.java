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

    private ProblemProperties() {
    }
}
