package com.back.operator.api;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/**
 * 운영 통계 (정책 10.5). 개수와 합계만 담고 이용자를 알아볼 수 있는 값은 담지 않는다.
 * 숫자는 지금 보관 중인 기록으로 계산한다(영구 삭제된 그룹·스페이스와 지워진 대화 기록은 빠진다).
 */
public final class OperatorStatsDto {

    private OperatorStatsDto() {
    }

    /** 추이를 묶는 단위. 한국 시간 기준이고 주는 월요일에 시작한다 */
    public enum Unit {
        DAY, WEEK, MONTH
    }

    @Schema(description = "지금 시점의 현황. 지금 보관 중인 기록 기준")
    public record OverviewRes(Instant generatedAt, Users users, Groups groups, Spaces spaces, Handovers handovers,
            Files files, Knowledge knowledge) {
    }

    /**
     * @param active           활성 이용자
     * @param withdrawn        탈퇴한 이용자(누적)
     * @param twoFactorEnabled 2단계 인증을 켠 활성 이용자
     * @param operators        활성 운영자
     */
    public record Users(long active, long withdrawn, long twoFactorEnabled, long operators) {
    }

    /** @param archived 삭제되어 보관 중(영구 삭제 전) */
    public record Groups(long active, long archived) {
    }

    /**
     * @param archived   스페이스나 그 그룹이 삭제되어 보관 중
     * @param unassigned 담당자가 없는 활성 스페이스
     */
    public record Spaces(long active, long archived, long unassigned) {
    }

    /** @param ongoing 살아 있는 스페이스의 진행 중인 인계(서명 단계이고 기한 전) */
    public record Handovers(long ongoing) {
    }

    /** 저장한 파일. 휴지통과 보관 중 스페이스의 파일도 포함한다(저장소를 실제로 차지하는 양) */
    public record Files(long count, long totalBytes) {
    }

    /** 살아 있는 스페이스의 자료 반영 상태. {@code pending}은 대기와 처리 중을 합한 값 */
    public record Knowledge(long pending, long failed, long unsupported) {
    }

    @Schema(description = "기간별 추이. 지금 보관 중인 기록 기준이며, 빈 버킷도 0으로 모두 준다")
    public record TrendsRes(Unit unit, LocalDate from, LocalDate to, String zone, List<Bucket> buckets) {
    }

    /**
     * 버킷 하나. {@code start}·{@code end}는 조회 범위에 맞춰 자른 날짜(양 끝 포함)다.
     *
     * @param handoversCanceled 거부, 긴급 재지정, 운영자 취소로 취소된 인계
     * @param handoversExpired  기한이 지난 인계(정리 작업 전인 것 포함)
     */
    public record Bucket(LocalDate start, LocalDate end, long signups, long withdrawals, long handoversStarted,
            long handoversCompleted, long handoversCanceled, long handoversExpired, long chatQuestions) {
    }
}
