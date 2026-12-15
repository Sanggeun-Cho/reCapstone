package com.back.operator.query;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/**
 * 운영 통계 조회 (MyBatis, SELECT 전용). SQL은 같은 이름의 XML에 있다. 개수와 합계만 읽는다 (정책 10.5).
 */
@Mapper
public interface OperatorStatsQueryMapper {

    /** 이용자 수. 운영자와 이용자를 역할로 가르고, 탈퇴는 활성 계정의 {@code deleted_at}으로 본다 */
    UserCounts countUsers();

    record UserCounts(long active, long withdrawn, long twoFactorEnabled, long operators) {
    }

    GroupCounts countGroups();

    record GroupCounts(long active, long archived) {
    }

    /** 스페이스 수. 그룹이 삭제되어도 스페이스 행의 {@code deleted_at}은 그대로라 그룹 조건까지 본다 */
    SpaceCounts countSpaces();

    record SpaceCounts(long active, long archived, long unassigned) {
    }

    /** 살아 있는 스페이스의 진행 중인 인계(서명 단계이고 {@code now < expires_at}) */
    long countOngoingHandovers(@Param("now") Instant now);

    /** 파일 수와 용량. 휴지통과 보관 중 스페이스의 파일도 포함한다 */
    FileCounts countFiles();

    record FileCounts(long count, long totalBytes) {
    }

    /** 자료 반영 상태. 살아 있는 스페이스의 파일·문서 잡만 센다 */
    KnowledgeCounts countKnowledge();

    record KnowledgeCounts(long pending, long failed, long unsupported) {
    }

    /**
     * 추이의 모든 시리즈를 한 번에 센다. 한국 날짜 하루 단위로 묶어 돌려주고(건수가 0인 날은 없다),
     * 단위(주·월) 묶기는 서비스가 한다. 범위는 {@code [rangeStart, rangeEnd)}.
     */
    List<SeriesRow> countSeries(@Param("rangeStart") Instant rangeStart, @Param("rangeEnd") Instant rangeEnd,
            @Param("now") Instant now, @Param("zone") String zone);

    /** @param series {@code SIGNUP}·{@code WITHDRAWAL}·{@code STARTED}·{@code COMPLETED}·{@code CANCELED}·{@code EXPIRED}·{@code CHAT} */
    record SeriesRow(String series, LocalDate day, long count) {
    }
}
