package com.back.operator.application;

import com.back.common.error.BusinessException;
import com.back.common.error.ErrorCode;
import com.back.operator.OperatorProperties;
import com.back.operator.api.OperatorStatsDto;
import com.back.operator.api.OperatorStatsDto.Bucket;
import com.back.operator.api.OperatorStatsDto.Unit;
import com.back.operator.query.OperatorStatsQueryMapper;
import com.back.operator.query.OperatorStatsQueryMapper.SeriesRow;
import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class OperatorStatsQueryServiceImpl implements OperatorStatsQueryService {

    /** 한 번에 볼 수 있는 기간(일). 정책 10.5 제3항 */
    private static final int MAX_DAYS = 366;
    /** 기본 조회 기간(일). {@code to}에서 하루를 뺀 만큼 거슬러 올라간다 */
    private static final int DEFAULT_DAYS = 30;

    private final OperatorGuard operatorGuard;
    private final OperatorStatsQueryMapper mapper;
    private final OperatorProperties properties;
    private final Clock clock;

    @Override
    public OperatorStatsDto.OverviewRes overview(long operatorId) {
        operatorGuard.check(operatorId);
        Instant now = clock.instant();

        var users = mapper.countUsers();
        var groups = mapper.countGroups();
        var spaces = mapper.countSpaces();
        var files = mapper.countFiles();
        var knowledge = mapper.countKnowledge();
        return new OperatorStatsDto.OverviewRes(now,
                new OperatorStatsDto.Users(users.active(), users.withdrawn(), users.twoFactorEnabled(),
                        users.operators()),
                new OperatorStatsDto.Groups(groups.active(), groups.archived()),
                new OperatorStatsDto.Spaces(spaces.active(), spaces.archived(), spaces.unassigned()),
                new OperatorStatsDto.Handovers(mapper.countOngoingHandovers(now)),
                new OperatorStatsDto.Files(files.count(), files.totalBytes()),
                new OperatorStatsDto.Knowledge(knowledge.pending(), knowledge.failed(), knowledge.unsupported()));
    }

    @Override
    public OperatorStatsDto.TrendsRes trends(long operatorId, @Nullable Unit unit, @Nullable LocalDate from,
            @Nullable LocalDate to) {
        operatorGuard.check(operatorId);
        // 요청마다 지금을 한 번만 읽어 오늘 판정과 모든 쿼리가 같은 시각을 쓴다
        Instant now = clock.instant();
        ZoneId zone = properties.stats().zone();
        LocalDate today = LocalDate.ofInstant(now, zone);

        // 기원전 날짜는 날짜 계산과 DB 시각 범위를 벗어나 500이 되므로 범위 오류로 막는다
        if (isBeforeCommonEra(from) || isBeforeCommonEra(to)) {
            throw new BusinessException(ErrorCode.STATS_RANGE_INVALID);
        }
        Unit effectiveUnit = unit == null ? Unit.DAY : unit;
        LocalDate effectiveTo = to == null ? today : to;
        LocalDate effectiveFrom = from == null ? effectiveTo.minusDays(DEFAULT_DAYS - 1) : from;
        validateRange(effectiveFrom, effectiveTo, today);

        // 범위를 Java가 [from 시작, to 다음 날 시작)으로 바꿔 시각 열에 그대로 건다
        Instant rangeStart = effectiveFrom.atStartOfDay(zone).toInstant();
        Instant rangeEnd = effectiveTo.plusDays(1).atStartOfDay(zone).toInstant();
        List<SeriesRow> rows = mapper.countSeries(rangeStart, rangeEnd, now, zone.getId());

        Map<LocalDate, Counter> buckets = emptyBuckets(effectiveUnit, effectiveFrom, effectiveTo);
        for (SeriesRow row : rows) {
            buckets.get(bucketStart(effectiveUnit, row.day(), effectiveFrom)).add(row.series(), row.count());
        }
        List<Bucket> result = new ArrayList<>(buckets.size());
        buckets.forEach((start, counter) -> result.add(counter.toBucket(start)));
        return new OperatorStatsDto.TrendsRes(effectiveUnit, effectiveFrom, effectiveTo, zone.getId(), result);
    }

    private static boolean isBeforeCommonEra(@Nullable LocalDate date) {
        return date != null && date.getYear() < 1;
    }

    /** 거꾸로이거나, 오늘 뒤이거나, 366일을 넘으면 {@code STATS_RANGE_INVALID} (정책 10.5 제3항) */
    private static void validateRange(LocalDate from, LocalDate to, LocalDate today) {
        boolean invalid = from.isAfter(to) || to.isAfter(today)
                || ChronoUnit.DAYS.between(from, to) + 1 > MAX_DAYS;
        if (invalid) {
            throw new BusinessException(ErrorCode.STATS_RANGE_INVALID);
        }
    }

    /** 단위로 나눈 버킷을 시간 순으로 모두 만든다. 양 끝 버킷은 범위에 맞춰 자른다 */
    private static Map<LocalDate, Counter> emptyBuckets(Unit unit, LocalDate from, LocalDate to) {
        Map<LocalDate, Counter> buckets = new TreeMap<>();
        LocalDate start = from;
        while (!start.isAfter(to)) {
            LocalDate end = bucketEnd(unit, start);
            if (end.isAfter(to)) {
                end = to;
            }
            buckets.put(start, new Counter(end));
            start = end.plusDays(1);
        }
        return buckets;
    }

    /** {@code day}가 든 버킷의 시작일. 범위 앞쪽 버킷은 {@code from}에서 시작한다 */
    private static LocalDate bucketStart(Unit unit, LocalDate day, LocalDate from) {
        LocalDate natural = switch (unit) {
            case DAY -> day;
            case WEEK -> day.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
            case MONTH -> day.withDayOfMonth(1);
        };
        return natural.isBefore(from) ? from : natural;
    }

    /** {@code start}에서 시작하는 버킷의 마지막 날(범위 자르기 전) */
    private static LocalDate bucketEnd(Unit unit, LocalDate start) {
        return switch (unit) {
            case DAY -> start;
            case WEEK -> start.with(TemporalAdjusters.nextOrSame(DayOfWeek.SUNDAY));
            case MONTH -> start.with(TemporalAdjusters.lastDayOfMonth());
        };
    }

    /** 버킷 하나의 시리즈별 합계 */
    private static final class Counter {

        private final LocalDate end;
        private long signups;
        private long withdrawals;
        private long started;
        private long completed;
        private long canceled;
        private long expired;
        private long chat;

        private Counter(LocalDate end) {
            this.end = end;
        }

        private void add(String series, long count) {
            switch (series) {
                case "SIGNUP" -> signups += count;
                case "WITHDRAWAL" -> withdrawals += count;
                case "STARTED" -> started += count;
                case "COMPLETED" -> completed += count;
                case "CANCELED" -> canceled += count;
                case "EXPIRED" -> expired += count;
                case "CHAT" -> chat += count;
                default -> throw new IllegalStateException("알 수 없는 통계 시리즈: " + series);
            }
        }

        private Bucket toBucket(LocalDate start) {
            return new Bucket(start, end, signups, withdrawals, started, completed, canceled, expired, chat);
        }
    }
}
