package com.back.chat;

import static org.assertj.core.api.Assertions.assertThat;

import com.back.chat.application.ChatModelException;
import com.back.support.ChatTestSupport;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 자료 반영의 재시도 (정책 6.2 제1항). 지수 백오프, 최대 시도 횟수, 오류 종류만 저장, {@code SKIP LOCKED}.
 */
class EmbeddingRetryTest extends ChatTestSupport {

    @Test
    @DisplayName("JOB-01: 임베딩이 2번 실패한 뒤 성공하면 DONE, attempts 3, 실패 사이 next_attempt_at 간격이 늘어난다")
    void backoffThenSuccess() throws Exception {
        embeddingModel.failTimes(2, ChatModelException.unavailable());
        long f = uploadOne(null, "a.txt", "재시도할 내용");

        drain();
        Map<String, Object> first = jobOfItem(f);
        assertThat(first.get("status")).isEqualTo("PENDING");
        assertThat(first.get("attempts")).isEqualTo(1);
        Duration firstWait = Duration.between(clock.instant(), instant(first, "next_attempt_at"));
        assertThat(firstWait).isPositive();
        assertThat(drain()).as("기한 전에는 다시 집지 않는다").isZero();

        clock.advance(firstWait);
        drain();
        Map<String, Object> second = jobOfItem(f);
        assertThat(second.get("attempts")).isEqualTo(2);
        Duration secondWait = Duration.between(clock.instant(), instant(second, "next_attempt_at"));
        assertThat(secondWait).as("간격이 늘어난다").isGreaterThan(firstWait);

        clock.advance(secondWait);
        drain();
        Map<String, Object> done = jobOfItem(f);
        assertThat(done.get("status")).isEqualTo("DONE");
        assertThat(done.get("attempts")).isEqualTo(3);
        assertThat(chunksOfItem(f)).isPositive();
    }

    @Test
    @DisplayName("JOB-02: 계속 실패하면 5번째 뒤 FAILED, last_error_code=EMBEDDING_FAILED, 오류 본문·키는 저장하지 않는다")
    void failedAfterMaxAttempts() throws Exception {
        String secret = "TEST-MARKER-NOT-A-KEY";
        embeddingModel.failAlways(new ChatModelException(ChatModelException.Kind.UNAVAILABLE, null,
                new RuntimeException("upstream body with key " + secret)));
        long f = uploadOne(null, "a.txt", "계속 실패하는 내용");

        for (int i = 0; i < 5; i++) {
            drain();
            clock.advance(Duration.ofDays(1));
        }

        Map<String, Object> job = jobOfItem(f);
        assertThat(job.get("status")).isEqualTo("FAILED");
        assertThat(job.get("attempts")).isEqualTo(5);
        assertThat(job.get("last_error_code")).isEqualTo("EMBEDDING_FAILED");
        assertThat(job.values().stream().filter(v -> v != null).map(Object::toString))
                .noneMatch(value -> value.contains(secret) || value.contains("upstream"));

        drain();
        assertThat(jobOfItem(f).get("attempts")).as("FAILED는 다시 집지 않는다").isEqualTo(5);
    }

    @Test
    @DisplayName("JOB-03: FAILED 파일을 다시 업로드하면 PENDING, attempts 0")
    void reuploadResetsFailedJob() throws Exception {
        long f = uploadAndEmbed("a.txt", "처음 내용");
        jdbcTemplate.update("""
                UPDATE embedding_job SET status = 'FAILED', attempts = 5, last_error_code = 'EMBEDDING_FAILED'
                WHERE drive_item_id = ?""", f);

        upload(BOB, s, List.of(file("a.txt", "다시 올린 내용")), "onConflict=REPLACE");

        Map<String, Object> job = jobOfItem(f);
        assertThat(job.get("status")).isEqualTo("PENDING");
        assertThat(job.get("attempts")).isEqualTo(0);
    }

    @Test
    @DisplayName("JOB-04: 다른 처리기가 잠근 행은 건너뛴다(SKIP LOCKED). 기다리지 않고 다른 행을 집는다")
    void skipLockedRow() throws Exception {
        long f1 = uploadOne(null, "1.txt", "하나");
        long f2 = uploadOne(null, "2.txt", "둘");
        long job1 = ((Number) jobOfItem(f1).get("id")).longValue();
        long job2 = ((Number) jobOfItem(f2).get("id")).longValue();
        CountDownLatch locked = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);

        try (ExecutorService executor = Executors.newSingleThreadExecutor()) {
            Future<?> holder = executor.submit(() -> transactionTemplate.executeWithoutResult(status -> {
                jdbcTemplate.queryForList("SELECT id FROM embedding_job WHERE id = ? FOR UPDATE", job1);
                locked.countDown();
                try {
                    release.await(10, TimeUnit.SECONDS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }));
            assertThat(locked.await(10, TimeUnit.SECONDS)).isTrue();

            Optional<Long> claimed;
            try (ExecutorService claimer = Executors.newSingleThreadExecutor()) {
                claimed = claimer.submit(() -> worker.claim()).get(5, TimeUnit.SECONDS);
            } finally {
                release.countDown();
            }
            holder.get(10, TimeUnit.SECONDS);

            assertThat(claimed).contains(job2);
        }
        assertThat(worker.claim()).contains(job1);
        assertThat(List.of(jobStatusOfItem(f1), jobStatusOfItem(f2))).containsOnly("RUNNING");
    }

    @Test
    @DisplayName("JOB-04: 처리기 2개가 동시에 집으면 한 행을 한 처리기만 집는다")
    void concurrentClaimsAreDisjoint() throws Exception {
        List<org.springframework.mock.web.MockMultipartFile> files = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            files.add(file(i + ".txt", "내용 " + i));
        }
        upload(BOB, s, files);
        assertThat(jobsOfSpace(s)).isEqualTo(10);

        List<Long> claimed = new java.util.concurrent.CopyOnWriteArrayList<>();
        try (ExecutorService executor = Executors.newFixedThreadPool(2)) {
            List<Future<?>> futures = new ArrayList<>();
            for (int t = 0; t < 2; t++) {
                futures.add(executor.submit(() -> {
                    for (Optional<Long> id = worker.claim(); id.isPresent(); id = worker.claim()) {
                        claimed.add(id.get());
                    }
                }));
            }
            for (Future<?> future : futures) {
                future.get(30, TimeUnit.SECONDS);
            }
        }

        Set<Long> unique = new HashSet<>(claimed);
        assertThat(claimed).hasSize(10);
        assertThat(unique).hasSize(10);
    }

    private static Instant instant(Map<String, Object> row, String column) {
        return ((Timestamp) row.get(column)).toInstant();
    }
}
