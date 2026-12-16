package com.back.operator;

import static com.back.operator.api.OperatorStatsDto.Unit.DAY;
import static com.back.operator.api.OperatorStatsDto.Unit.MONTH;
import static com.back.operator.api.OperatorStatsDto.Unit.WEEK;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import com.back.operator.api.OperatorStatsDto;
import com.back.operator.api.OperatorStatsDto.Bucket;
import com.back.operator.api.OperatorStatsDto.OverviewRes;
import com.back.operator.api.OperatorStatsDto.TrendsRes;
import com.back.support.OperatorStatsTestSupport;
import com.back.support.QueryCounter;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.function.Supplier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * 운영 통계 조회 서비스 (TEST_SPEC STAT-02~08, 10~16, 23). 보안 필터를 거치지 않고 서비스를 직접 부른다.
 */
class OperatorStatsQueryTest extends OperatorStatsTestSupport {

    @Autowired
    QueryCounter queryCounter;

    @BeforeEach
    void atNow() {
        moveTo(NOW);
    }

    // --- 권한 ---

    @Test
    @DisplayName("STAT-02: 이용자·비밀번호 설정 전 운영자는 ACCESS_DENIED, 2단계 인증이 꺼진 운영자는 OPERATOR_TWO_FACTOR_REQUIRED (두 메서드 모두)")
    void guardOnBothMethods() {
        // 근거: 정책 10.2, 10.5 제1항
        // given
        long pendingOperator = newUser();
        setUser(pendingOperator, "PENDING", "OPERATOR", null, null);

        // when / then
        assertThat(denied(bob, () -> statsService.overview(bob))).isEqualTo("ACCESS_DENIED");
        assertThat(denied(bob, () -> statsService.trends(bob, null, null, null))).isEqualTo("ACCESS_DENIED");
        assertThat(denied(pendingOperator, () -> statsService.overview(pendingOperator))).isEqualTo("ACCESS_DENIED");
        assertThat(denied(pendingOperator, () -> statsService.trends(pendingOperator, null, null, null)))
                .isEqualTo("ACCESS_DENIED");
        assertThat(denied(op0, () -> statsService.overview(op0))).isEqualTo("OPERATOR_TWO_FACTOR_REQUIRED");
        assertThat(denied(op0, () -> statsService.trends(op0, null, null, null)))
                .isEqualTo("OPERATOR_TWO_FACTOR_REQUIRED");
    }

    // --- 현황 ---

    @Test
    @DisplayName("STAT-03: 이용자 수는 활성·탈퇴·2단계 인증을 역할과 상태로 가르고, 운영자는 활성 운영자만 센다")
    void userCounts() {
        // 근거: 정책 10.5 제1항 (현황: 이용자·운영자)
        // given
        OverviewRes before = overview();

        long a1 = newUser();
        newUser();
        newUser();
        enableTwoFactorRow(a1);
        long withdrawn = newUser();
        setUser(withdrawn, "ACTIVE", "USER", NOW.minus(Duration.ofDays(3)), NOW.minus(Duration.ofDays(1)));
        long pending = newUser();
        setUser(pending, "PENDING", "USER", null, null);
        setCreatedAt(pending, NOW.minus(Duration.ofHours(1)));
        long expiredPending = newUser();
        setUser(expiredPending, "PENDING", "USER", null, NOW.minus(Duration.ofHours(1)));
        long pendingOperator = newUser();
        setUser(pendingOperator, "PENDING", "OPERATOR", null, null);
        long clearedOperator = newUser();
        setUser(clearedOperator, "PENDING", "OPERATOR", null, NOW.minus(Duration.ofHours(1)));

        // when
        OverviewRes after = overview();

        // then
        assertThat(after.users().active() - before.users().active()).isEqualTo(3);
        assertThat(after.users().withdrawn() - before.users().withdrawn()).isEqualTo(1);
        assertThat(after.users().twoFactorEnabled() - before.users().twoFactorEnabled()).isEqualTo(1);
        assertThat(after.users().operators()).as("op1, op0만").isEqualTo(2);
        assertThat(after.users().twoFactorEnabled()).as("op1(2단계 인증 켬)은 이용자 수에 들지 않음").isEqualTo(1);
        assertThat(after.users().active()).as("픽스처 이용자 5 + 새 활성 3, 운영자 제외").isEqualTo(8);
    }

    @Test
    @DisplayName("STAT-04: 스페이스는 그룹이 삭제되어도 행의 deleted_at이 없으므로 그룹 조건까지 보고 활성·보관 중을 가른다")
    void groupAndSpaceCounts() {
        // 근거: 정책 10.5 제1항 (현황: 그룹과 스페이스), 2.6
        // given
        OverviewRes before = overview();
        Fixture04 f = fixture04();

        // when
        OverviewRes after = overview();

        // then
        assertThat(after.groups().active() - before.groups().active()).isEqualTo(1);
        assertThat(after.groups().archived() - before.groups().archived()).isEqualTo(1);
        assertThat(after.spaces().active() - before.spaces().active()).as("S1, S2").isEqualTo(2);
        assertThat(after.spaces().archived() - before.spaces().archived()).as("S3, G2 아래 S4").isEqualTo(2);
        assertThat(after.spaces().unassigned() - before.spaces().unassigned()).as("S2").isEqualTo(1);
        assertThat(f.s4()).isPositive();
    }

    @Test
    @DisplayName("STAT-05: 보관 기간이 지난 그룹이 영구 삭제되면 그 그룹과 스페이스는 보관 중 수에서 빠진다")
    void purgedGroupDropsOut() {
        // 근거: 정책 10.5 제4항, 2.6
        // given
        OverviewRes before = overview();
        fixture04();
        // when
        purgeService.purgeExpired();

        OverviewRes after = overview();

        // then
        assertThat(after.groups().archived() - before.groups().archived()).isZero();
        assertThat(after.spaces().archived() - before.spaces().archived()).as("S3만").isEqualTo(1);
    }

    @Test
    @DisplayName("STAT-06: 진행 중인 인계는 서명 단계이고 지금 < 기한이며 스페이스가 살아 있는 것만 센다")
    void ongoingHandovers() {
        // 근거: 정책 10.5 제1항 (현황: 진행 중인 인계), 6.12
        // given
        Instant started = NOW.minus(Duration.ofDays(13));
        insertSigning(newSpace(), started, NOW.plusSeconds(1));
        insertSigning(newSpace(), started, NOW);
        long done = newSpace();
        insertHandover(done, "COMPLETED", started, started.plus(Duration.ofDays(14)), NOW.minus(Duration.ofDays(1)),
                null);
        long canceled = newSpace();
        insertHandover(canceled, "CANCELED", started, started.plus(Duration.ofDays(14)), NOW.minus(Duration.ofDays(1)),
                "REJECTED");
        long archived = newSpace();
        insertSigning(archived, started, NOW.plus(Duration.ofDays(1)));
        deleteSpaceRow(archived, NOW.minus(Duration.ofHours(1)));

        // when / then
        assertThat(overview().handovers().ongoing()).isEqualTo(1);
    }

    @Test
    @DisplayName("STAT-07: 파일 수와 용량은 휴지통·보관 중 스페이스의 파일까지 세고 폴더는 세지 않는다")
    void fileCounts() {
        // 근거: 정책 10.5 제1항 (현황: 파일의 수와 용량)
        // given
        OverviewRes before = overview();
        insertFile(s, null, 10);
        long trashedFolder = insertFolder(s, null, true);
        insertFile(s, trashedFolder, 20);
        insertFolder(s, null, false);
        long archived = newSpace();
        insertFile(archived, null, 30);
        deleteSpaceRow(archived, NOW.minus(Duration.ofHours(1)));

        // when
        OverviewRes after = overview();

        // then
        assertThat(after.files().count() - before.files().count()).isEqualTo(3);
        assertThat(after.files().totalBytes() - before.files().totalBytes()).isEqualTo(60);
        assertThat(after.files().count()).as("픽스처에는 파일이 없다").isEqualTo(3);
    }

    @Test
    @DisplayName("STAT-07a: 운영자 한 명 말고 아무 데이터도 없으면 모든 숫자가 0이고 null이 없다")
    void emptyDatabase() {
        // 근거: 정책 10.5 제1항, 제2항
        // given
        truncateAll();
        long operator = createOperator("solo-op@example.com", "운영자");
        turnOnTwoFactor(operator, com.back.auth.support.Totp.newSecret(), com.back.auth.support.RecoveryCodes.generate());

        // when
        OverviewRes res = as(operator, () -> statsService.overview(operator));

        // then
        assertThat(res.generatedAt()).isEqualTo(NOW);
        assertThat(res.users()).isEqualTo(new OperatorStatsDto.Users(0, 0, 0, 1));
        assertThat(res.groups()).isEqualTo(new OperatorStatsDto.Groups(0, 0));
        assertThat(res.spaces()).isEqualTo(new OperatorStatsDto.Spaces(0, 0, 0));
        assertThat(res.handovers()).isEqualTo(new OperatorStatsDto.Handovers(0));
        assertThat(res.files()).isEqualTo(new OperatorStatsDto.Files(0, 0));
        assertThat(res.knowledge()).isEqualTo(new OperatorStatsDto.Knowledge(0, 0, 0));
    }

    @Test
    @DisplayName("STAT-08: 자료 반영 상태는 살아 있는 스페이스의 파일·문서 잡을 세고, 휴지통 파일 잡은 넣고 보관 중 스페이스 잡은 뺀다")
    void knowledgeCounts() {
        // 근거: 정책 10.5 제1항 (현황: 챗봇 자료 반영 상태), 6.2
        // given
        insertFileJob(s, insertFile(s, null, 1), "PENDING");
        insertFileJob(s, insertFile(s, null, 1), "RUNNING");
        insertFileJob(s, insertFile(s, null, 1), "DONE");
        insertFileJob(s, insertFile(s, null, 1), "DONE");
        insertDocumentJob(s, insertDraftDocument(s), "FAILED");
        insertFileJob(s, insertFile(s, null, 1), "UNSUPPORTED");
        insertFileJob(s, insertTrashedFile(s, 1), "UNSUPPORTED");
        long archived = newSpace();
        insertFileJob(archived, insertFile(archived, null, 1), "FAILED");
        deleteSpaceRow(archived, NOW.minus(Duration.ofHours(1)));

        // when / then
        assertThat(overview().knowledge()).isEqualTo(new OperatorStatsDto.Knowledge(2, 1, 2));
    }

    // --- 추이 ---

    @Test
    @DisplayName("STAT-10: 날짜 버킷은 한국 시간 자정으로 나뉜다")
    void dayBucketsUseKoreanMidnight() {
        // 근거: 정책 10.5 제3항 (한국 시간 기준 일 단위)
        // given
        long a = newUser();
        setUser(a, "ACTIVE", "USER", Instant.parse("2026-12-01T14:59:59Z"), null);
        long b = newUser();
        setUser(b, "ACTIVE", "USER", Instant.parse("2026-12-01T15:00:00Z"), null);

        // when
        TrendsRes res = trends(DAY, "2026-12-01", "2026-12-02");

        // then
        assertThat(res.buckets()).hasSize(2);
        assertThat(bucket(res, "2026-12-01").signups()).isEqualTo(1);
        assertThat(bucket(res, "2026-12-02").signups()).isEqualTo(1);
    }

    @Test
    @DisplayName("STAT-10a: 범위 앞날 마지막 순간과 뒷날 첫 순간의 기록은 범위에 들지 않는다")
    void rangeEdgesExcludeNeighborDays() {
        // 근거: 정책 10.5 제3항 (한국 시간 기준 일 단위)
        // given
        String[] activatedAt = {"2026-12-01T14:59:59Z", "2026-12-01T15:00:00Z", "2026-12-02T14:59:59Z",
                "2026-12-02T15:00:00Z"};
        for (String at : activatedAt) {
            setUser(newUser(), "ACTIVE", "USER", Instant.parse(at), null);
        }

        // when
        TrendsRes res = trends(DAY, "2026-12-02", "2026-12-02");

        // then
        assertThat(res.buckets()).hasSize(1);
        assertThat(bucket(res, "2026-12-02").signups()).as("12-02 한국 0시 이상, 12-03 한국 0시 미만만").isEqualTo(2);
    }

    @Test
    @DisplayName("STAT-11: 주 버킷은 월요일에 시작하고 양 끝은 범위에 맞춰 잘린다")
    void weekBuckets() {
        // 근거: 정책 10.5 제3항 (주는 월요일 시작)
        // given: 범위 끝(12-15)이 오늘 이후가 되지 않도록 지금을 12-15로 옮긴다(오늘 이후 날짜는 고를 수 없다, 정책 10.5 제3항)
        moveTo(Instant.parse("2026-12-15T03:00:00Z"));

        // when
        TrendsRes res = trends(WEEK, "2026-12-02", "2026-12-15");

        // then
        assertThat(dates(res)).containsExactly("2026-12-02~2026-12-06", "2026-12-07~2026-12-13",
                "2026-12-14~2026-12-15");
        assertThat(res.unit()).isEqualTo(WEEK);
        assertThat(res.zone()).isEqualTo("Asia/Seoul");
    }

    @Test
    @DisplayName("STAT-11a: 주 버킷은 그 주 안의 여러 날 기록을 합하고, 월요일 0시 경계로 다음 주에 넣는다")
    void weekBucketsSumDays() {
        // 근거: 정책 10.5 제3항 (주는 월요일 시작)
        // given
        for (String date : List.of("2026-12-02", "2026-12-04", "2026-12-07", "2026-12-10")) {
            setUser(newUser(), "ACTIVE", "USER", kstNoon(date), null);
        }
        setUser(newUser(), "ACTIVE", "USER", Instant.parse("2026-12-06T15:00:00Z"), null);

        // when
        TrendsRes res = trends(WEEK, "2026-12-02", "2026-12-10");

        // then
        assertThat(dates(res)).containsExactly("2026-12-02~2026-12-06", "2026-12-07~2026-12-10");
        assertThat(res.buckets().get(0).signups()).as("12-02, 12-04").isEqualTo(2);
        assertThat(res.buckets().get(1).signups()).as("12-07 0시(한국) 정각 기록, 12-07, 12-10").isEqualTo(3);
    }

    @Test
    @DisplayName("STAT-12b: 월 버킷은 그 달 안의 여러 날 기록을 합하고, 달이 바뀌는 한국 자정 경계로 나눈다")
    void monthBucketsSumDays() {
        // 근거: 정책 10.5 제3항 (월 단위)
        // given
        for (String date : List.of("2026-11-25", "2026-11-30", "2026-12-01", "2026-12-05")) {
            setUser(newUser(), "ACTIVE", "USER", kstNoon(date), null);
        }
        setUser(newUser(), "ACTIVE", "USER", Instant.parse("2026-11-30T14:59:59Z"), null);

        // when
        TrendsRes res = trends(MONTH, "2026-11-20", "2026-12-05");

        // then
        assertThat(dates(res)).containsExactly("2026-11-20~2026-11-30", "2026-12-01~2026-12-05");
        assertThat(res.buckets().get(0).signups()).as("11-25, 11-30 낮, 11-30 23:59:59").isEqualTo(3);
        assertThat(res.buckets().get(1).signups()).as("12-01, 12-05").isEqualTo(2);
    }

    @Test
    @DisplayName("STAT-12: 월 버킷은 달력의 달로 나뉘고 양 끝은 범위에 맞춰 잘린다")
    void monthBuckets() {
        // 근거: 정책 10.5 제3항 (월 단위)
        // given
        // when
        TrendsRes res = trends(MONTH, "2026-09-15", "2026-11-10");

        // then
        assertThat(dates(res)).containsExactly("2026-09-15~2026-09-30", "2026-10-01~2026-10-31",
                "2026-11-01~2026-11-10");
    }

    @Test
    @DisplayName("STAT-12a: 연도 경계를 넘는 주도 월요일에서 일요일까지 한 버킷이다")
    void weekAcrossYear() {
        // 근거: 정책 10.5 제3항 (주는 월요일 시작)
        // given
        moveTo(Instant.parse("2027-01-05T03:00:00Z"));

        // when
        TrendsRes res = trends(WEEK, "2026-12-25", "2027-01-05");

        // then
        assertThat(dates(res)).containsExactly("2026-12-25~2026-12-27", "2026-12-28~2027-01-03",
                "2027-01-04~2027-01-05");
    }

    @Test
    @DisplayName("STAT-13: 데이터가 없는 범위도 빈 버킷을 0으로 모두 준다")
    void emptyBuckets() {
        // 근거: 정책 10.5 제3항 (기간별 추이)
        // given
        // when
        TrendsRes res = trends(DAY, "2026-11-01", "2026-11-07");

        // then
        assertThat(res.buckets()).hasSize(7);
        assertThat(res.buckets()).allSatisfy(b -> assertThat(List.of(b.signups(), b.withdrawals(),
                b.handoversStarted(), b.handoversCompleted(), b.handoversCanceled(), b.handoversExpired(),
                b.chatQuestions())).containsOnly(0L));
    }

    @Test
    @DisplayName("STAT-14: 인계 시리즈 — 시작·완료·취소는 그 시각, 만료는 정리 전 행까지 기한(≤ 지금)으로 센다")
    void handoverSeries() {
        // 근거: 정책 10.5 제1항 (추이: 인계의 시작·완료·취소·기한 만료), 6.12
        // given
        Duration days14 = Duration.ofDays(14);
        Instant d3 = kstNoon("2026-12-03");
        insertHandover(newSpace(), "COMPLETED", d3, d3.plus(days14), kstNoon("2026-12-05"), null);
        insertHandover(newSpace(), "CANCELED", d3, d3.plus(days14), kstNoon("2026-12-04"), "REJECTED");
        insertHandover(newSpace(), "CANCELED", d3, d3.plus(days14), kstNoon("2026-12-04"), "FORCED_REASSIGNMENT");
        Instant expired = kstNoon("2026-12-06");
        insertHandover(newSpace(), "CANCELED", expired.minus(days14), expired, expired, "EXPIRED");
        Instant uncleaned = kstNoon("2026-12-07");
        insertSigning(newSpace(), uncleaned.minus(days14), uncleaned);
        insertSigning(newSpace(), NOW.minus(days14), NOW);
        insertSigning(newSpace(), NOW.plusSeconds(1).minus(days14), NOW.plusSeconds(1));
        Instant future = kstNoon("2026-12-20");
        insertSigning(newSpace(), future.minus(days14), future);

        // when
        TrendsRes res = trends(DAY, "2026-12-01", "2026-12-11");

        // then
        assertThat(res.buckets()).hasSize(11);
        assertThat(bucket(res, "2026-12-03").handoversStarted()).isEqualTo(3);
        assertThat(bucket(res, "2026-12-06").handoversStarted()).as("미래 기한 건").isEqualTo(1);
        assertThat(res.buckets().stream().mapToLong(Bucket::handoversStarted).sum())
                .as("만료 건들은 범위 밖(11-22, 11-23, 11-27)에 시작").isEqualTo(4);
        assertThat(bucket(res, "2026-12-05").handoversCompleted()).isEqualTo(1);
        assertThat(bucket(res, "2026-12-04").handoversCanceled()).isEqualTo(2);
        assertThat(bucket(res, "2026-12-06").handoversExpired()).isEqualTo(1);
        assertThat(bucket(res, "2026-12-07").handoversExpired()).isEqualTo(1);
        assertThat(bucket(res, "2026-12-11").handoversExpired()).as("expires_at = now는 만료, now + 1초는 아님")
                .isEqualTo(1);
        assertThat(res.buckets().stream().mapToLong(Bucket::handoversCompleted).sum()).isEqualTo(1);
        assertThat(res.buckets().stream().mapToLong(Bucket::handoversCanceled).sum()).isEqualTo(2);
        assertThat(res.buckets().stream().mapToLong(Bucket::handoversExpired).sum()).isEqualTo(3);
    }

    @Test
    @DisplayName("STAT-15: 챗봇 질문 수는 리셋된 기록도 센다")
    void chatQuestionsIncludeReset() {
        // 근거: 정책 10.5 제1항 (추이: 챗봇 질문), 6.3
        // given
        Instant d5 = kstNoon("2026-12-05");
        insertChatMessage(s, bob, "질문1", d5, null);
        insertChatMessage(s, bob, "질문2", d5.plusSeconds(60), NOW.minus(Duration.ofDays(1)));
        insertChatMessage(s, bob, "질문3", d5.plusSeconds(120), NOW.minus(Duration.ofDays(1)));

        // when
        TrendsRes res = trends(DAY, "2026-12-01", "2026-12-10");

        // then
        assertThat(bucket(res, "2026-12-05").chatQuestions()).isEqualTo(3);
    }

    @Test
    @DisplayName("STAT-16: 탈퇴는 이용자의 탈퇴만, 가입은 이용자의 인증 완료만 센다(뒤에 탈퇴했어도 가입은 셈)")
    void signupsAndWithdrawals() {
        // 근거: 정책 10.5 제1항 (추이: 가입, 탈퇴)
        // given
        Instant d5 = kstNoon("2026-12-05");
        long withdrawn = newUser();
        setUser(withdrawn, "ACTIVE", "USER", kstNoon("2026-12-02"), d5);
        long expiredPending = newUser();
        setUser(expiredPending, "PENDING", "USER", null, d5);
        long clearedOperator = newUser();
        setUser(clearedOperator, "PENDING", "OPERATOR", null, d5);
        long activatedOperator = newUser();
        setUser(activatedOperator, "ACTIVE", "OPERATOR", d5, null);

        // when
        TrendsRes res = trends(DAY, "2026-12-01", "2026-12-10");

        // then
        assertThat(bucket(res, "2026-12-05").withdrawals()).isEqualTo(1);
        assertThat(bucket(res, "2026-12-02").signups()).isEqualTo(1);
        assertThat(bucket(res, "2026-12-05").signups()).as("운영자는 가입에 들지 않음").isZero();
        assertThat(res.buckets().stream().mapToLong(Bucket::signups).sum()).isEqualTo(1);
        assertThat(res.buckets().stream().mapToLong(Bucket::withdrawals).sum()).isEqualTo(1);
    }

    @Test
    @DisplayName("STAT-23: SQL 수는 버킷 수와 데이터 건수에 관계없이 같다 (NFR-04)")
    void constantQueryCount() {
        // 근거: NFR-04 (정책 10.5 제3항의 기간과 무관한 조회 비용)
        // given
        insertChatMessage(s, bob, "질문", kstNoon("2026-12-05"), null);

        // when
        queryCounter.reset();
        trends(DAY, "2026-12-05", "2026-12-11");
        int week = queryCounter.count();
        queryCounter.reset();
        trends(DAY, "2025-12-11", "2026-12-11");
        int year = queryCounter.count();
        // then
        assertThat(week).isPositive().isEqualTo(year);

        queryCounter.reset();
        overview();
        int few = queryCounter.count();
        for (int i = 0; i < 5; i++) {
            insertSigning(newSpace(), NOW.minus(Duration.ofDays(1)), NOW.plus(Duration.ofDays(1)));
            insertFile(s, null, 1);
        }
        queryCounter.reset();
        overview();
        assertThat(queryCounter.count()).isPositive().isEqualTo(few);
    }

    // --- 도우미 ---

    private record Fixture04(long g1, long g2, long s4) {
    }

    /**
     * STAT-04 상태: G1(활성)에 S1(담당자 bob)·S2(담당자 없음)·S3(지금 삭제), G2(31일 전 삭제)에 S4(행은 살아 있음).
     */
    private Fixture04 fixture04() {
        long g1 = createGroup(alice, "G1");
        join(g1, alice, bob);
        long s1 = createSpace(alice, g1, "S1");
        assign(alice, s1, bob);
        createSpace(alice, g1, "S2");
        long s3 = createSpace(alice, g1, "S3");
        deleteSpaceRow(s3, NOW);
        long g2 = createGroup(alice, "G2");
        long s4 = createSpace(alice, g2, "S4");
        deleteGroupRow(g2, NOW.minus(Duration.ofDays(31)));
        return new Fixture04(g1, g2, s4);
    }

    private String denied(long userId, Supplier<?> call) {
        Throwable thrown = catchThrowable(() -> as(userId, call));
        return errorCode(thrown);
    }

    @Test
    @DisplayName("OPS-130a: 운영자 취소(OPERATOR_CANCELLED)도 인계 취소 추이에 센다")
    void operatorCancelledCountsAsCanceled() {
        // 근거: 정책 10.5 제1항(인계 취소 추이), 10.7 제4항
        // given
        Instant d3 = kstNoon("2026-12-03");
        insertHandover(newSpace(), "CANCELED", d3, d3.plus(Duration.ofDays(14)), kstNoon("2026-12-04"),
                "OPERATOR_CANCELLED");

        // when
        TrendsRes res = trends(DAY, "2026-12-01", "2026-12-11");

        // then
        assertThat(bucket(res, "2026-12-04").handoversCanceled()).isEqualTo(1);
        assertThat(res.buckets().stream().mapToLong(Bucket::handoversCanceled).sum()).isEqualTo(1);
    }
}
