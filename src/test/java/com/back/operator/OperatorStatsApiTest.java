package com.back.operator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.back.auth.support.RecoveryCodes;
import com.back.auth.support.Totp;
import com.back.support.OperatorStatsTestSupport;
import jakarta.servlet.http.Cookie;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * 운영 통계 API (TEST_SPEC STAT-01, 09, 17~20). 보안 필터를 포함한 MockMvc로 확인한다.
 */
class OperatorStatsApiTest extends OperatorStatsTestSupport {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    /** 응답에서 문자열 값을 가질 수 있는 필드 (STAT-09) */
    private static final List<String> STRING_FIELDS = List.of("generatedAt", "unit", "from", "to", "zone", "start",
            "end");

    @BeforeEach
    void atNow() {
        moveTo(NOW);
    }

    @Test
    @DisplayName("STAT-01: 운영자 확인 세션만 두 통계 API를 쓴다")
    void authorization() throws Exception {
        // 근거: 정책 10.2, 10.5 제1항
        // given
        long tfaUser = createUser("tfa@example.com", "이단계", null);
        byte[] tfaSecret = Totp.newSecret();
        turnOnTwoFactor(tfaUser, tfaSecret, RecoveryCodes.generate());
        Cookie tfaSession = mfaSession("tfa@example.com", tfaSecret);
        Cookie op1Partial = sessionCookie(login(OP1, PASSWORD).andExpect(status().isOk()).andReturn());

        // when
        for (String url : List.of(OVERVIEW, TRENDS)) {
            // then
            get(url, ANON).andExpect(status().isUnauthorized());
            assertThat(code(get(url, BOB).andExpect(status().isForbidden()))).isEqualTo("ACCESS_DENIED");
            assertThat(code(getWith(tfaSession, url).andExpect(status().isForbidden()))).isEqualTo("ACCESS_DENIED");
            assertThat(code(getWith(op0Session(), url).andExpect(status().isForbidden())))
                    .isEqualTo("OPERATOR_TWO_FACTOR_REQUIRED");
            getWith(op1Partial, url).andExpect(status().isUnauthorized());
            get(url, OP1).andExpect(status().isOk());
        }
    }

    @Test
    @DisplayName("STAT-09: 응답에는 개수·날짜만 있고 픽스처의 개인정보·이름·내용이 없으며, 조회는 운영 기록을 남기지 않는다")
    void noPersonalDataAndNoLog() throws Exception {
        // 근거: 정책 10.5 제2항, 제5항
        // given
        long user = createUser("secret-person@example.com", "비밀인물이름", null);
        long group = createGroup(alice, "비밀그룹이름");
        join(group, alice, user);
        long space = createSpace(alice, group, "비밀스페이스이름");
        assign(alice, space, user);
        long file = insertFile(space, null, 123);
        jdbcTemplate.update("UPDATE drive_item SET name = '비밀파일이름.txt', name_key = '비밀파일이름.txt' WHERE id = ?",
                file);
        insertChatMessage(space, user, "비밀질문문구", NOW.minus(Duration.ofHours(1)), null);
        insertSigning(newSpace(), NOW.minus(Duration.ofDays(1)), NOW.plus(Duration.ofDays(13)));
        List<String> secrets = List.of("secret-person@example.com", "비밀인물이름", "비밀그룹이름", "비밀스페이스이름",
                "비밀파일이름", "비밀질문문구", ALICE, BOB, "앨리스", "밥");

        // when
        for (String url : List.of(OVERVIEW, TRENDS)) {
            long logsBefore = operationLogCount();
            String body = body(get(url, OP1).andExpect(status().isOk()));

            // then
            assertThat(operationLogCount()).as(url + " 조회는 운영 기록을 남기지 않는다").isEqualTo(logsBefore);
            for (String secret : secrets) {
                assertThat(body).as(url).doesNotContain(secret);
            }
            List<String> stringFields = new ArrayList<>();
            collectStringFields("", JSON.readTree(body), stringFields);
            assertThat(stringFields).as(url + "의 문자열 값 필드").allSatisfy(path ->
                    assertThat(STRING_FIELDS).contains(path.substring(path.lastIndexOf('.') + 1)));
        }
    }

    @Test
    @DisplayName("STAT-17: 범위가 거꾸로이거나 366일을 넘거나 오늘 뒤면 STATS_RANGE_INVALID, 형식 오류는 INVALID_INPUT")
    void rangeValidation() throws Exception {
        // 근거: 정책 10.5 제3항 (366일, 오늘 이후 불가)
        // given: 픽스처 외에 따로 만드는 전제 없음 (지금 = NOW)
        // when / then
        assertThat(code(trends("?from=2026-12-10&to=2026-12-01").andExpect(status().isBadRequest())))
                .isEqualTo("STATS_RANGE_INVALID");
        assertThat(code(trends("?from=2025-12-10&to=2026-12-11").andExpect(status().isBadRequest())))
                .as("367일").isEqualTo("STATS_RANGE_INVALID");
        ResultActions max = trends("?from=2025-12-11&to=2026-12-11").andExpect(status().isOk());
        assertThat(read(max, "$.buckets.length()").toString()).as("366일").isEqualTo("366");
        assertThat(code(trends("?to=2026-12-12").andExpect(status().isBadRequest()))).as("내일")
                .isEqualTo("STATS_RANGE_INVALID");
        assertThat(code(trends("?from=2026-12-12").andExpect(status().isBadRequest()))).as("from만 내일")
                .isEqualTo("STATS_RANGE_INVALID");
        for (String bad : List.of("?unit=YEAR", "?unit=day", "?from=2026-13-01", "?to=2026-02-29")) {
            assertThat(code(trends(bad).andExpect(status().isBadRequest()))).as(bad).isEqualTo("INVALID_INPUT");
        }
    }

    @Test
    @DisplayName("STAT-17a: 기원전 같은 극단 연도는 서버 오류가 아니라 STATS_RANGE_INVALID")
    void extremeYears() throws Exception {
        // 근거: 정책 10.5 제3항 (고를 수 있는 기간의 한도)
        // given: 픽스처 외에 따로 만드는 전제 없음 (지금 = NOW)

        // when / then
        for (String bad : List.of("?to=-999999999-01-01", "?from=-5000-01-01&to=-5000-01-01", "?from=-5000-01-01")) {
            assertThat(code(trends(bad).andExpect(status().isBadRequest()))).as(bad).isEqualTo("STATS_RANGE_INVALID");
        }
    }

    @Test
    @DisplayName("STAT-18: 값이 없거나 빈 값이면 오늘까지 30일, 일 단위. from이나 to 하나만 있으면 나머지를 채운다")
    void defaults() throws Exception {
        // 근거: 정책 10.5 제3항
        // given: 픽스처 외에 따로 만드는 전제 없음 (지금 = NOW)
        // when
        for (String query : List.of("", "?unit=&from=&to=")) {
            ResultActions res = trends(query).andExpect(status().isOk());
            // then
            assertThat(read(res, "$.unit").toString()).as(query).isEqualTo("DAY");
            assertThat(read(res, "$.from").toString()).as(query).isEqualTo("2026-11-12");
            assertThat(read(res, "$.to").toString()).as(query).isEqualTo("2026-12-11");
            assertThat(read(res, "$.buckets.length()").toString()).as(query).isEqualTo("30");
        }
        assertRange(trends("?from=2026-12-01").andExpect(status().isOk()), "2026-12-01", "2026-12-11");
        assertRange(trends("?to=2026-12-05").andExpect(status().isOk()), "2026-11-06", "2026-12-05");
    }

    @Test
    @DisplayName("STAT-19: 오늘은 UTC 날짜가 아니라 한국 날짜다")
    void todayIsKoreanDate() throws Exception {
        // 근거: 정책 10.5 제3항 (한국 시간 기준)
        // given
        moveTo(Instant.parse("2026-12-10T15:30:00Z"));

        // when
        ResultActions res = trends("").andExpect(status().isOk());

        // then
        assertThat(read(res, "$.to").toString()).isEqualTo("2026-12-11");
    }

    @Test
    @DisplayName("STAT-20: from = to이면 어느 단위든 버킷이 하나다")
    void singleDay() throws Exception {
        // 근거: 정책 10.5 제3항
        // given
        for (String unit : List.of("DAY", "WEEK", "MONTH")) {
            // when
            ResultActions res = trends("?unit=" + unit + "&from=2026-12-09&to=2026-12-09").andExpect(status().isOk());
            // then
            assertThat(read(res, "$.buckets.length()").toString()).as(unit).isEqualTo("1");
            assertThat(read(res, "$.buckets[0].start").toString()).as(unit).isEqualTo("2026-12-09");
            assertThat(read(res, "$.buckets[0].end").toString()).as(unit).isEqualTo("2026-12-09");
        }
    }

    @Test
    @DisplayName("STAT-20a: 오늘 하루만 고를 수 있다 (to = 오늘은 허용 경계)")
    void todayOnly() throws Exception {
        // 근거: 정책 10.5 제3항 (오늘 이후만 고를 수 없다)
        // given: 픽스처 외에 따로 만드는 전제 없음 (지금 = NOW, 한국 2026-12-11)

        // when
        ResultActions res = trends("?from=2026-12-11&to=2026-12-11").andExpect(status().isOk());

        // then
        assertThat(read(res, "$.buckets.length()").toString()).isEqualTo("1");
        assertThat(read(res, "$.buckets[0].start").toString()).isEqualTo("2026-12-11");
    }

    // --- 도우미 ---

    private ResultActions trends(String query) throws Exception {
        return get(TRENDS + query, OP1);
    }

    private ResultActions getWith(Cookie session, String url) throws Exception {
        return mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get(url).cookie(session));
    }

    private static void assertRange(ResultActions res, String from, String to) throws Exception {
        assertThat(read(res, "$.from").toString()).isEqualTo(from);
        assertThat(read(res, "$.to").toString()).isEqualTo(to);
    }

    /** 문자열 값을 가진 필드의 경로를 모은다 */
    private static void collectStringFields(String path, JsonNode node, List<String> out) {
        if (node.isString()) {
            out.add(path);
        } else if (node.isObject()) {
            for (Map.Entry<String, JsonNode> e : node.properties()) {
                collectStringFields(path + "." + e.getKey(), e.getValue(), out);
            }
        } else if (node.isArray()) {
            for (JsonNode child : node) {
                collectStringFields(path, child, out);
            }
        }
    }
}
