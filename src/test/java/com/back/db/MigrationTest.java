package com.back.db;

import static org.assertj.core.api.Assertions.assertThat;

import com.back.support.IntegrationTest;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.postgresql.PostgreSQLContainer;

class MigrationTest extends IntegrationTest {

    @Autowired
    JdbcTemplate jdbcTemplate;

    @Autowired
    PostgreSQLContainer postgres;

    @Test
    @DisplayName("NFR-06: 빈 DB에 Flyway를 적용한 뒤 애플리케이션이 기동한다")
    void migrationsApplyOnEmptyDatabase() {
        Integer failed = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM flyway_schema_history WHERE NOT success", Integer.class);
        Integer v1 = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM flyway_schema_history WHERE version = '1' AND success", Integer.class);

        assertThat(failed).isZero();
        assertThat(v1).isOne();
    }

    @Test
    @DisplayName("V1: vector 확장이 설치된다")
    void vectorExtensionInstalled() {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM pg_extension WHERE extname = 'vector'", Integer.class);

        assertThat(count).isOne();
    }

    @Test
    @DisplayName("OPS-09: 마이그레이션에는 계정을 넣지 않는다. 빈 DB에 적용한 뒤 users와 operation_log에 행이 없다")
    void noAccountsSeeded() {
        // 공용 DB는 다른 테스트가 비우므로 행 수를 믿을 수 없다. 같은 컨테이너에 빈 DB를 따로 만들어 운영 마이그레이션만 적용한다
        String database = "ops09_" + System.nanoTime();
        String url = postgres.getJdbcUrl();
        String user = postgres.getUsername();
        String password = postgres.getPassword();
        String target = url.replaceFirst("/[^/?]+(\\?|$)", "/" + database + "$1");
        jdbcTemplate.execute("CREATE DATABASE " + database);
        try {
            Flyway.configure()
                    .dataSource(target, user, password)
                    .locations("classpath:db/migration")
                    .load()
                    .migrate();
            JdbcTemplate fresh = new JdbcTemplate(new DriverManagerDataSource(target, user, password));

            assertThat(fresh.queryForObject(
                    "SELECT count(*) FROM flyway_schema_history WHERE version = '8' AND success", Integer.class)).isOne();
            assertThat(fresh.queryForObject("SELECT count(*) FROM users", Integer.class)).isZero();
            assertThat(fresh.queryForObject("SELECT count(*) FROM operation_log", Integer.class)).isZero();
        } finally {
            jdbcTemplate.execute("DROP DATABASE IF EXISTS " + database + " WITH (FORCE)");
        }
    }
}
