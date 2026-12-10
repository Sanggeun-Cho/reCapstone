package com.back.operator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.back.operator.application.OperatorBootstrapService;
import com.back.operator.application.OperatorBootstrapService.Settings;
import com.back.support.AuthApiTest;
import com.back.support.OperatorTestSupport;
import com.back.user.domain.User;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

/**
 * 첫 운영자 (TEST_SPEC OPS-01~08, 정책 10.1 제2항). 컨텍스트를 다시 띄우지 않고 설정값을 바꿔 서비스를 직접 부른다.
 */
@ExtendWith(OutputCaptureExtension.class)
class OperatorBootstrapTest extends AuthApiTest {

    private static final String EMAIL = "op@example.com";
    private static final String PASSWORD_8 = "Op-pass1";
    private static final String SECRET_PASSWORD = "Very-Secret-Op-Password-42";

    @Autowired
    OperatorBootstrapService bootstrapService;

    @Test
    @DisplayName("OPS-01: 운영자가 없으면 정규화한 이메일로 활성 운영자를 만들고 운영 기록을 남긴다")
    void createsFirstOperator() {
        bootstrapService.bootstrap(new Settings("Op@Example.com ", PASSWORD_8, null));

        Map<String, Object> row = jdbcTemplate.queryForMap("SELECT * FROM users WHERE role = 'OPERATOR'");
        assertThat(row.get("deleted_at")).isNull();
        assertThat(row.get("email")).isEqualTo(EMAIL);
        assertThat(row.get("name")).isEqualTo("운영자");
        assertThat(row.get("status")).isEqualTo("ACTIVE");
        assertThat(row.get("totp_enabled_at")).isNull();
        Instant now = clock.instant();
        assertThat(((java.sql.Timestamp) row.get("email_verified_at")).toInstant()).isEqualTo(now);
        assertThat(((java.sql.Timestamp) row.get("created_at")).toInstant()).isEqualTo(now);
        String hash = (String) row.get("password_hash");
        assertThat(hash).startsWith("{bcrypt}");
        assertThat(passwordEncoder.matches(PASSWORD_8, hash)).isTrue();

        long id = ((Number) row.get("id")).longValue();
        Map<String, Object> log = jdbcTemplate.queryForMap("SELECT * FROM operation_log");
        assertThat(log.get("action")).isEqualTo("OPERATOR_BOOTSTRAPPED");
        assertThat(((Number) log.get("operator_id")).longValue()).isEqualTo(id);
        assertThat(log.get("target_type")).isEqualTo("USER");
        assertThat(((Number) log.get("target_id")).longValue()).isEqualTo(id);
        assertThat(log.get("reason")).isEqualTo("첫 실행 시 서버 설정으로 생성");
        assertThat(((java.sql.Timestamp) log.get("occurred_at")).toInstant()).isEqualTo(now);
    }

    @Test
    @DisplayName("OPS-02: 운영자가 이미 있으면 다른 값이든 같은 이메일이든 아무것도 바꾸지 않는다")
    void existingOperatorUntouched() {
        bootstrapService.bootstrap(new Settings(EMAIL, PASSWORD_8, "처음"));
        String hash = passwordHashOf(EMAIL);
        long logs = operationLogs();

        bootstrapService.bootstrap(new Settings("other@example.com", "Other-pass-1", "다른"));
        bootstrapService.bootstrap(new Settings(EMAIL, "Changed-pass-1", "바뀜"));

        assertThat(operators()).isEqualTo(1);
        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM users", Long.class)).isOne();
        assertThat(jdbcTemplate.queryForObject("SELECT name FROM users WHERE email = ?", String.class, EMAIL))
                .isEqualTo("처음");
        assertThat(passwordHashOf(EMAIL)).isEqualTo(hash);
        assertThat(operationLogs()).isEqualTo(logs);
    }

    @Test
    @DisplayName("OPS-03: 둘 다 비었으면 조용히, 하나만 있으면 빠진 키 이름을 적은 경고 한 줄만 남기고 만들지 않는다(값은 남기지 않음)")
    void missingSettingsSkip(CapturedOutput output) {
        bootstrapService.bootstrap(new Settings(null, null, null));
        bootstrapService.bootstrap(new Settings("", "", null));
        assertThat(warnings(output)).isZero();

        bootstrapService.bootstrap(new Settings(EMAIL, null, null));
        assertThat(warningLines(output)).singleElement().asString().contains("OPERATOR_BOOTSTRAP_PASSWORD");
        bootstrapService.bootstrap(new Settings(null, SECRET_PASSWORD, null));
        assertThat(warningLines(output)).hasSize(2).last().asString().contains("OPERATOR_BOOTSTRAP_EMAIL");
        bootstrapService.bootstrap(new Settings(EMAIL, "", null));
        assertThat(warningLines(output)).hasSize(3).last().asString().contains("OPERATOR_BOOTSTRAP_PASSWORD");
        bootstrapService.bootstrap(new Settings("", SECRET_PASSWORD, null));
        assertThat(warningLines(output)).hasSize(4).last().asString().contains("OPERATOR_BOOTSTRAP_EMAIL");

        assertThat(output.getAll()).doesNotContain(EMAIL).doesNotContain(SECRET_PASSWORD);
        assertThat(operators()).isZero();
        assertThat(operationLogs()).isZero();
    }

    @Test
    @DisplayName("OPS-04: 비밀번호 7자·65자, 이메일 형식 오류·255자, 이름 51자는 기동을 멈추고, 메시지에 키 이름과 규칙이 있으며 비밀번호가 없다")
    void invalidSettingsFail() {
        record Case(Settings settings, String key, String rule) {
        }
        List<Case> invalid = List.of(
                new Case(new Settings(EMAIL, "Abc-123", null), "OPERATOR_BOOTSTRAP_PASSWORD", "길이"),
                new Case(new Settings(EMAIL, "A".repeat(65), null), "OPERATOR_BOOTSTRAP_PASSWORD", "길이"),
                new Case(new Settings("not-an-email", SECRET_PASSWORD, null), "OPERATOR_BOOTSTRAP_EMAIL", "형식"),
                new Case(new Settings(OperatorTestSupport.emailOfLength(255), SECRET_PASSWORD, null),
                        "OPERATOR_BOOTSTRAP_EMAIL", "길이"),
                new Case(new Settings(EMAIL, SECRET_PASSWORD, "이".repeat(51)), "OPERATOR_BOOTSTRAP_NAME", "길이"));

        for (Case c : invalid) {
            assertThatThrownBy(() -> bootstrapService.bootstrap(c.settings()))
                    .as(c.key() + " " + c.rule())
                    .isInstanceOf(IllegalStateException.class)
                    .satisfies(e -> assertThat(e.getMessage())
                            .contains(c.key())
                            .contains(c.rule())
                            .doesNotContain(c.settings().password()));
        }
        assertThat(operators()).isZero();
    }

    @Test
    @DisplayName("OPS-05: 비밀번호 64자·공백 8자는 성공하고, 이름이 공백뿐이면 '운영자'로 만든다")
    void boundaryValuesAccepted() {
        bootstrapService.bootstrap(new Settings(EMAIL, "B".repeat(64), "   "));
        assertThat(operators()).isEqualTo(1);
        assertThat(jdbcTemplate.queryForObject("SELECT name FROM users WHERE email = ?", String.class, EMAIL))
                .isEqualTo("운영자");

        removeOperators();
        bootstrapService.bootstrap(new Settings(EMAIL, " ".repeat(8), null));
        assertThat(operators()).isEqualTo(1);
        assertThat(passwordEncoder.matches(" ".repeat(8), passwordHashOf(EMAIL))).isTrue();
    }

    @Test
    @DisplayName("OPS-06: 활성 이용자나 기한 안의 인증 대기 계정이 쓰는 이메일이면 키 이름과 이유를 알리며 기동을 멈추고 이용자 역할은 그대로다")
    void emailInUseFails() {
        long bob = createActiveUser("bob@example.com");
        userRepository.saveAndFlush(User.pending("pending@example.com", passwordEncoder.encode("x-password"), "대기", null));

        for (String email : List.of("bob@example.com", "pending@example.com")) {
            assertThatThrownBy(() -> bootstrapService.bootstrap(new Settings(email, SECRET_PASSWORD, null)))
                    .as(email)
                    .isInstanceOf(IllegalStateException.class)
                    .satisfies(e -> assertThat(e.getMessage())
                            .contains("OPERATOR_BOOTSTRAP_EMAIL")
                            .contains("이미 쓰는 이메일")
                            .doesNotContain(SECRET_PASSWORD));
        }

        assertThat(jdbcTemplate.queryForObject("SELECT role FROM users WHERE id = ?", String.class, bob)).isEqualTo("USER");
        assertThat(operators()).isZero();
    }

    @Test
    @DisplayName("OPS-07: 기한이 지난 인증 대기 계정은 치우고 운영자를 만든다")
    void expiredPendingDiscarded() {
        long old = userRepository.saveAndFlush(
                User.pending(EMAIL, passwordEncoder.encode("x-password"), "대기", null)).getId();
        clock.advance(Duration.ofHours(24));

        bootstrapService.bootstrap(new Settings(EMAIL, SECRET_PASSWORD, null));

        assertThat(jdbcTemplate.queryForObject("SELECT deleted_at IS NOT NULL FROM users WHERE id = ?", Boolean.class, old))
                .isTrue();
        assertThat(operators()).isEqualTo(1);
    }

    @Test
    @DisplayName("OPS-08: 두 스레드가 동시에 실행해도 둘 다 예외 없이 끝나고 운영자는 하나다")
    void concurrentBootstrap() throws Exception {
        Settings settings = new Settings(EMAIL, SECRET_PASSWORD, null);
        CountDownLatch started = new CountDownLatch(2);
        CountDownLatch ready = new CountDownLatch(1);
        Callable<Void> task = () -> {
            started.countDown();
            ready.await();
            bootstrapService.bootstrap(settings);
            return null;
        };
        List<Future<Void>> futures = new ArrayList<>();
        try (ExecutorService executor = Executors.newFixedThreadPool(2)) {
            futures.add(executor.submit(task));
            futures.add(executor.submit(task));
            assertThat(started.await(10, TimeUnit.SECONDS)).isTrue();
            ready.countDown();
            for (Future<Void> future : futures) {
                future.get(30, TimeUnit.SECONDS);
            }
        }

        assertThat(operators()).isEqualTo(1);
        assertThat(operationLogs()).isEqualTo(1);
    }

    private long operators() {
        return jdbcTemplate.queryForObject(
                "SELECT count(*) FROM users WHERE role = 'OPERATOR' AND deleted_at IS NULL", Long.class);
    }

    private long operationLogs() {
        return jdbcTemplate.queryForObject("SELECT count(*) FROM operation_log", Long.class);
    }

    private String passwordHashOf(String email) {
        return jdbcTemplate.queryForObject(
                "SELECT password_hash FROM users WHERE email = ? AND deleted_at IS NULL", String.class, email);
    }

    private void removeOperators() {
        transactionTemplate.executeWithoutResult(status -> {
            jdbcTemplate.queryForObject("SELECT set_config('app.purge', 'on', true)", String.class);
            jdbcTemplate.update("DELETE FROM operation_log");
            jdbcTemplate.update("DELETE FROM users WHERE role = 'OPERATOR'");
        });
    }

    private static long warnings(CapturedOutput output) {
        return warningLines(output).size();
    }

    private static List<String> warningLines(CapturedOutput output) {
        return output.getAll().lines()
                .filter(line -> line.contains("WARN") && line.contains("OperatorBootstrap"))
                .toList();
    }
}
