package com.back.operator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.back.support.OperatorQueryTestSupport;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 운영자의 운영 기록 조회 L12 (TEST_SPEC 10장 운영 조회 OPS-98~99b, 정책 10.4, 10.5).
 *
 * <p>운영 기록은 SQL로 넣는다. 운영자 추가 API를 두 번 부르면 재확인 코드 때문에 시계가 움직여 기간 조건의 기준 시각을 잡기 어렵다.
 */
class OperatorLogQueryApiTest extends OperatorQueryTestSupport {

    @BeforeEach
    void warmOperatorSession() throws Exception {
        session(OP1);
    }

    private static String enc(Instant instant) {
        return instant.toString(); // MockMvc가 URL 템플릿을 인코딩하므로 미리 인코딩하지 않는다
    }

    private List<Long> logIds(String query) throws Exception {
        return ids(opBody("/operation-logs" + query), "$.content[*].id");
    }

    private long lastLogId() {
        return count("SELECT max(id) FROM operation_log");
    }

    @Test
    @DisplayName("OPS-98: 운영자·작업·대상·기간(양 끝 포함)으로 거르고 최근 순이다")
    void filters() throws Exception {
        // 근거: 정책 10.5 제1항, 10.4
        // given: 운영 기록 3건
        long op2 = createOperator("op2@example.com", "운영자2");
        Instant t3 = clock.instant();
        Instant t2 = t3.minus(Duration.ofHours(1));
        Instant t1 = t3.minus(Duration.ofHours(2));
        insertOperationLog(op1, "OPERATOR_BOOTSTRAPPED", "USER", carol, t1);
        long a = lastLogId();
        insertOperationLog(op1, "USER", dave, t2);
        long b = lastLogId();
        insertOperationLog(op2, "GROUP", g, t3);
        long c = lastLogId();

        // when / then
        assertThat(logIds("")).containsExactly(c, b, a);
        assertThat(logIds("?operatorId=" + op1)).containsExactly(b, a);
        assertThat(logIds("?targetType=GROUP&targetId=" + g)).containsExactly(c);
        assertThat(logIds("?targetType=GROUP&targetId=999999")).isEmpty();
        assertThat(logIds("?targetType=GROUP")).containsExactly(c);
        assertThat(logIds("?targetType=USER")).containsExactly(b, a);
        assertThat(logIds("?targetType=USER&targetId=" + dave)).containsExactly(b);
        assertThat(logIds("?action=OPERATOR_ADDED")).containsExactly(c, b);
        assertThat(logIds("?action=OPERATOR_BOOTSTRAPPED")).containsExactly(a);
        assertThat(logIds("?from=" + enc(t2) + "&to=" + enc(t3))).containsExactly(c, b);
        assertThat(logIds("?from=" + enc(t2))).containsExactly(c, b);
        assertThat(logIds("?to=" + enc(t2))).containsExactly(b, a);
        assertThat(logIds("?from=" + enc(t2) + "&to=" + enc(t2))).containsExactly(b);
        assertThat(logIds("?operatorId=999999")).isEmpty();

        Map<String, Object> row = at(opBody("/operation-logs"), "$.content[0]");
        assertThat(row).containsOnlyKeys("id", "operator", "action", "targetType", "targetId", "reason", "occurredAt");
        assertThat(row).containsEntry("action", "OPERATOR_ADDED").containsEntry("targetType", "GROUP")
                .containsEntry("targetId", (int) g).containsEntry("reason", "테스트");
        assertThat((Map<String, Object>) row.get("operator")).containsEntry("id", (int) op2)
                .containsEntry("name", "운영자2").containsEntry("withdrawn", false);
        assertThat(Instant.parse((String) row.get("occurredAt"))).isEqualTo(t3);
    }

    @Test
    @DisplayName("OPS-99: 대상 종류 없는 대상 번호, 거꾸로 된 기간, 모르는 작업·대상 종류, 형식이 틀린 시각은 400")
    void invalidFilters() throws Exception {
        // 근거: 정책 10.5 제1항, 10.4
        // given: 현재 시각
        Instant now = clock.instant();
        // when / then
        for (String query : List.of(
                "?targetId=" + g,
                "?from=" + enc(now) + "&to=" + enc(now.minusSeconds(1)),
                "?action=NOPE",
                "?targetType=NOPE",
                "?from=" + "어제")) {
            opGet("/operation-logs" + query).andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
        }
    }

    @Test
    @DisplayName("OPS-99c: DB 시각 열이 받을 수 없는 먼 시각은 500이 아니라 400")
    void outOfRangeTimes() throws Exception {
        // 근거: 정책 10.5 제1항 (입력 검증)
        // when / then
        for (String query : List.of("?from=+300000-01-01T00:00:00Z", "?to=-5000-01-01T00:00:00Z")) {
            opGet("/operation-logs" + query).andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
        }
    }

    @Test
    @DisplayName("OPS-99b: 기록한 때부터 1년이 지난 기록은 정리 작업 전이어도 보이지 않는다")
    void pastRetentionHidden() throws Exception {
        // 근거: 정책 10.4 제3항, 10.5 제1항
        // given: 365일 정각 지난 기록과 1초 모자란 기록
        Instant now = clock.instant();
        insertOperationLog(op1, "USER", carol, now.minus(Duration.ofDays(365)));
        insertOperationLog(op1, "USER", dave, now.minus(Duration.ofDays(365)).plusSeconds(1));
        long b = lastLogId();

        // when / then
        assertThat(logIds("")).containsExactly(b);
        assertThat(operationLogCount()).as("전제: 정리 작업은 돌지 않았다").isEqualTo(2);
    }
}
