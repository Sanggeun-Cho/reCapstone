package com.back.operator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.back.auth.support.RecoveryCodes;
import com.back.auth.support.Totp;
import com.back.common.error.BusinessException;
import com.back.operator.api.OperatorDto;
import com.back.operator.application.OperatorQueryService;
import com.back.support.OperatorQueryTestSupport;
import jakarta.servlet.http.Cookie;
import java.util.List;
import java.util.function.Consumer;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

/**
 * 운영 조회 권한 공통 (TEST_SPEC 10장 운영 조회 OPS-70~74a). L1~L12 모두 같은 규칙을 따르는지 본다.
 */
class OperatorQueryAccessApiTest extends OperatorQueryTestSupport {

    @Autowired
    OperatorQueryService queryService;

    /** L1~L12. 대상 번호는 있든 없든 권한 검사가 먼저다. */
    private List<String> allUrls() {
        return List.of(
                OP + "/users",
                OP + "/users/" + bob,
                OP + "/groups",
                OP + "/groups/" + g,
                OP + "/groups/" + g + "/member-history",
                OP + "/spaces/" + s,
                OP + "/spaces/" + s + "/assignment-changes",
                OP + "/handovers",
                OP + "/spaces/" + s + "/handovers",
                OP + "/handovers/1",
                OP + "/spaces/" + s + "/chat-archives",
                OP + "/operation-logs");
    }

    /** 페이지 번호 목록 8개 (L1, L3, L5, L7, L8, L9, L11, L12) */
    private List<String> listUrls() {
        return List.of(
                OP + "/users",
                OP + "/groups",
                OP + "/groups/" + g + "/member-history",
                OP + "/spaces/" + s + "/assignment-changes",
                OP + "/handovers",
                OP + "/spaces/" + s + "/handovers",
                OP + "/spaces/" + s + "/chat-archives",
                OP + "/operation-logs");
    }

    @Test
    @DisplayName("OPS-70: 로그인하지 않았거나 op1이 로그인 1단계만 마친 세션이면 L1~L12 모두 401")
    void unauthenticated() throws Exception {
        // 근거: 정책 10.2 제3항, 10.5 제1항
        // given: 로그인 1단계만 마친 세션
        Cookie partial = sessionCookie(login(OP1, PASSWORD).andExpect(status().isOk()).andReturn());

        // when / then
        for (String url : allUrls()) {
            mockMvc.perform(MockMvcRequestBuilders.get(url)).andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
            mockMvc.perform(MockMvcRequestBuilders.get(url).cookie(partial)).andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
        }
    }

    @Test
    @DisplayName("OPS-71: 이용자(G의 OWNER alice, bob)는 L1~L12 모두 403 ACCESS_DENIED")
    void usersDenied() throws Exception {
        // 근거: 정책 10.5 제1항
        // when / then
        for (String url : allUrls()) {
            for (String email : List.of(ALICE, BOB)) {
                get(url, email).andExpect(status().isForbidden())
                        .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));
            }
        }

        // 2단계 인증을 켜고 로그인한 이용자의 세션도 운영자 API는 열리지 않는다(mfaVerifiedAt이 있어도 역할로 판정)
        byte[] bobSecret = Totp.newSecret();
        turnOnTwoFactor(bob, bobSecret, RecoveryCodes.generate());
        Cookie bobMfa = mfaSession(BOB, bobSecret);
        for (String url : allUrls()) {
            mockMvc.perform(MockMvcRequestBuilders.get(url).cookie(bobMfa)).andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));
        }
    }

    @Test
    @DisplayName("OPS-72: 2단계 인증을 등록하지 않은 op0 세션은 L1~L12 모두 403 OPERATOR_TWO_FACTOR_REQUIRED")
    void operatorWithoutTwoFactor() throws Exception {
        // 근거: 정책 10.2 제2항
        // given: 2단계 인증을 등록하지 않은 운영자 세션
        Cookie op0Session = op0Session();

        // when / then
        for (String url : allUrls()) {
            mockMvc.perform(MockMvcRequestBuilders.get(url).cookie(op0Session)).andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("OPERATOR_TWO_FACTOR_REQUIRED"));
        }
    }

    @Test
    @DisplayName("OPS-73: 서비스의 12개 메서드를 직접 부르면 OperatorGuard가 이용자·인증 대기 운영자·2단계 인증 없는 운영자를 막는다")
    void guardOnEveryMethod() throws Exception {
        // 근거: 정책 10.2 제2항·제3항, 10.5 제1항
        // given: 인증 대기 운영자
        addOperator(session(OP1), validAddBody()).andExpect(status().isCreated());
        long pendingOperator = jdbcTemplate.queryForObject(
                "SELECT id FROM users WHERE email = ? AND deleted_at IS NULL", Long.class, NEW_OP);

        List<Consumer<Long>> calls = List.of(
                id -> queryService.users(id, null, null, 1, 20),
                id -> queryService.user(id, bob),
                id -> queryService.groups(id, null, OperatorDto.GroupState.ALL, 1, 20),
                id -> queryService.group(id, g),
                id -> queryService.memberHistory(id, g, 1, 20),
                id -> queryService.space(id, s),
                id -> queryService.assignmentChanges(id, s, 1, 20),
                id -> queryService.handovers(id, OperatorDto.HandoverState.ALL, 1, 20),
                id -> queryService.spaceHandovers(id, s, 1, 20),
                id -> queryService.handover(id, 1L),
                id -> queryService.chatArchives(id, s, null, 1, 20),
                id -> queryService.operationLogs(id,
                        new OperatorDto.LogFilter(null, null, null, null, null, null), 1, 20));

        // when / then
        for (int i = 0; i < calls.size(); i++) {
            Consumer<Long> call = calls.get(i);
            assertThat(errorOf(bob, call)).as("메서드 %d, 이용자", i + 1).isEqualTo("ACCESS_DENIED");
            assertThat(errorOf(pendingOperator, call)).as("메서드 %d, 인증 대기 운영자", i + 1)
                    .isEqualTo("ACCESS_DENIED");
            assertThat(errorOf(op0, call)).as("메서드 %d, 2단계 인증 없는 운영자", i + 1)
                    .isEqualTo("OPERATOR_TWO_FACTOR_REQUIRED");
        }
    }

    private String errorOf(long userId, Consumer<Long> call) {
        Throwable thrown = catchThrowable(() -> as(userId, () -> {
            call.accept(userId);
            return null;
        }));
        assertThat(thrown).isInstanceOf(BusinessException.class);
        return errorCode(thrown);
    }

    @Test
    @DisplayName("OPS-74: 조회는 운영 기록을 남기지 않는다")
    void queriesAreNotLogged() throws Exception {
        // 근거: 정책 10.4 제1항, 10.5 제1항
        // given: 조회 전 운영 기록 수
        long before = operationLogCount();

        // when
        opGet("/users").andExpect(status().isOk());
        opGet("/groups/" + g).andExpect(status().isOk());
        opGet("/operation-logs").andExpect(status().isOk());

        // then
        assertThat(operationLogCount()).isEqualTo(before);
    }

    @Test
    @DisplayName("OPS-74a: 목록 8개의 페이지 경계 — size 0·101, page 0은 400, size 1·100은 200, 범위 밖 page는 빈 content")
    void pagingBoundaries() throws Exception {
        // 근거: 정책 10.5 제1항
        // when / then
        for (String url : listUrls()) {
            for (String bad : List.of("size=0", "size=101", "page=0")) {
                get(url + "?" + bad, OP1).andExpect(status().isBadRequest())
                        .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
            }
            get(url + "?size=1", OP1).andExpect(status().isOk()).andExpect(jsonPath("$.size").value(1))
                    .andExpect(jsonPath("$.content.length()").value(org.hamcrest.Matchers.lessThanOrEqualTo(1)));
            get(url + "?size=100", OP1).andExpect(status().isOk()).andExpect(jsonPath("$.size").value(100));

            String first = get(url, OP1).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
            long total = longAt(first, "$.totalElements");
            get(url + "?page=999", OP1).andExpect(status().isOk())
                    .andExpect(jsonPath("$.content.length()").value(0))
                    .andExpect(jsonPath("$.page").value(999))
                    .andExpect(jsonPath("$.totalElements").value(total));
        }
    }
}
