package com.back.operator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.back.support.OperatorQueryTestSupport;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 운영자의 회원 조회 L1·L2 (TEST_SPEC 10장 운영 조회 OPS-75~81, 정책 10.6, 7.7 제3항).
 */
class OperatorUserQueryApiTest extends OperatorQueryTestSupport {

    private static final String PENDING_EMAIL = "pending@example.com";

    /** 비밀값이나 로그인 상태가 응답에 섞이면 안 되는 필드 이름 */
    private static final List<String> SECRET_FIELDS = List.of("passwordHash", "password", "totpSecret",
            "recoveryCodes", "loginFailures", "notificationMailEnabled", "totpLastStep");

    private static String q(String value) {
        return value; // MockMvc가 URL 템플릿을 인코딩하므로 미리 인코딩하지 않는다
    }

    private long signupPending(String email) throws Exception {
        String body = signup(email, PASSWORD).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return longAt(body, "$.id");
    }

    private List<Long> userIds(String query) throws Exception {
        return ids(opBody("/users" + query), "$.content[*].id");
    }

    @Test
    @DisplayName("OPS-75: 회원 목록은 번호 내림차순 페이지이고 인증 대기 계정을 포함하며 비밀값을 내보내지 않는다")
    void listUsers() throws Exception {
        // 근거: 정책 10.6 제1항
        // given: 인증 대기 계정 추가
        long p = signupPending(PENDING_EMAIL);
        List<Long> all = List.of(alice, bob, carol, dave, mallory, op1, op0, p).stream()
                .sorted((a, b) -> Long.compare(b, a)).toList();

        // when / then
        String first = opBody("/users?size=3");
        assertThat(ids(first, "$.content[*].id")).containsExactlyElementsOf(all.subList(0, 3));
        assertThat(longAt(first, "$.totalElements")).isEqualTo(8);
        assertThat(longAt(first, "$.totalPages")).isEqualTo(3);
        Map<String, Object> row = at(first, "$.content[0]");
        assertThat(row).containsOnlyKeys("id", "email", "name", "role", "status", "twoFactorEnabled", "suspended", "createdAt");
        assertThat(row).containsEntry("id", (int) p).containsEntry("email", PENDING_EMAIL)
                .containsEntry("role", "USER").containsEntry("status", "PENDING")
                .containsEntry("twoFactorEnabled", false).containsEntry("suspended", false);

        // 운영자 행: 역할·2단계 인증 여부가 그대로 내려온다
        Map<String, Object> operatorRow = rows(opBody("/users?size=100"), "$.content[?(@.id == " + op1 + ")]")
                .getFirst();
        assertThat(operatorRow).containsEntry("role", "OPERATOR").containsEntry("status", "ACTIVE")
                .containsEntry("twoFactorEnabled", true);

        String second = opBody("/users?size=3&page=2");
        assertThat(ids(second, "$.content[*].id")).containsExactlyElementsOf(all.subList(3, 6));
    }

    @Test
    @DisplayName("OPS-76: 검색어는 이메일·이름 부분 일치, 대소문자 무시이고 공백뿐이면 조건 없음, 100자까지 받는다")
    void search() throws Exception {
        // 근거: 정책 10.6 제1항
        // when / then
        assertThat(userIds("?q=BOB")).containsExactly(bob);
        assertThat(userIds("?q=" + q("ob@"))).containsExactly(bob);
        assertThat(userIds("?q=" + q("리스"))).as("이름 일부(앨리스)").containsExactly(alice);
        assertThat(longAt(opBody("/users?q=" + q("   ")), "$.totalElements")).isEqualTo(7);
        opGet("/users?q=" + "a".repeat(100)).andExpect(status().isOk());
    }

    @Test
    @DisplayName("OPS-76a: 검색어에 NUL 문자가 있으면 500이 아니라 400")
    void nulInSearch() throws Exception {
        // 근거: 정책 10.6 제1항 (입력 검증)
        // when / then
        opGet("/users?q=a\u0000b").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
        opGet("/groups?q=a\u0000b").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
    }

    @Test
    @DisplayName("OPS-77: 검색어의 %, _, \\ 는 와일드카드가 아니라 글자 그대로 찾는다")
    void wildcardsAreLiteral() throws Exception {
        // 근거: 정책 10.6 제1항
        // given: 와일드카드 문자가 든 이름의 계정
        long x = createUser("x@example.com", "50%_할인\\", null);
        long z = createUser("z@example.com", "50%X할인", null); // % 는 있고 _ 와 역슬래시는 없다
        createUser("y@example.com", "500할인", null); // % 도 _ 도 역슬래시도 없다

        // when / then
        assertThat(userIds("?q=" + q("50%_"))).as("% 와 _ 를 모두 이스케이프").containsExactly(x);
        assertThat(userIds("?q=" + q("_"))).as("_ 만").containsExactly(x);
        assertThat(userIds("?q=" + q("%"))).as("% 만").containsExactlyInAnyOrder(x, z);
        assertThat(userIds("?q=" + q("\\"))).as("\\ 이스케이프 누락이면 리터럴 % 를 찾아 z도 걸린다").containsExactly(x);
    }

    @Test
    @DisplayName("OPS-78: role로 거르고, 모르는 role과 101자 검색어는 400")
    void roleFilterAndValidation() throws Exception {
        // 근거: 정책 10.6 제1항
        // when / then
        assertThat(userIds("?role=OPERATOR")).containsExactlyInAnyOrder(op1, op0);

        opGet("/users?role=ADMIN").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
        opGet("/users?q=" + "a".repeat(101)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
    }

    @Test
    @DisplayName("OPS-79: 탈퇴한 계정은 목록에 없고 상세는 탈퇴 시각과 빈 소속으로 보인다")
    void withdrawnUser() throws Exception {
        // 근거: 정책 10.6 제1항, 7.7 제3항
        // given: 탈퇴한 계정
        withdraw(mallory);

        // when / then
        assertThat(userIds("?q=mallory")).isEmpty();
        String body = opBody("/users/" + mallory);
        assertThat((Object) at(body, "$.withdrawnAt")).isNotNull();
        assertThat(rows(body, "$.groups")).isEmpty();
        assertThat(rows(body, "$.assignedSpaces")).isEmpty();
    }

    @Test
    @DisplayName("OPS-79a: 보관 중인 그룹의 OWNER가 탈퇴하면 상세에 그 그룹과 맡았던 스페이스가 DB에 남은 그대로 보인다")
    void withdrawnOwnerOfArchivedGroup() throws Exception {
        // 근거: 정책 10.6 제1항, 2.6 제4항
        // given: 보관 중인 그룹의 OWNER가 탈퇴
        long s3 = createSpace(alice, g, "S3");
        assign(alice, s3, alice);
        archiveG();
        withdraw(alice);

        // when
        String body = opBody("/users/" + alice);
        // then
        assertThat((Object) at(body, "$.withdrawnAt")).isNotNull();
        assertThat(rows(body, "$.groups")).singleElement().satisfies(group -> assertThat(group)
                .containsEntry("id", (int) g).containsEntry("owner", true).containsEntry("archived", true));
        assertThat(rows(body, "$.assignedSpaces")).singleElement().satisfies(space -> assertThat(space)
                .containsEntry("id", (int) s3).containsEntry("groupId", (int) g).containsEntry("archived", true));
    }

    @Test
    @DisplayName("OPS-79b: 다시 가입하거나 다시 추가해 치워진 인증 대기 계정의 상세는 404 (탈퇴가 아니다)")
    void discardedPendingAccountsAreNotFound() throws Exception {
        // 근거: 정책 10.6 제1항
        // given: 다시 가입·다시 추가해 치워진 인증 대기 계정
        long oldSignup = signupPending(PENDING_EMAIL);
        clock.advance(Duration.ofHours(24).plusMinutes(1));
        signupPending(PENDING_EMAIL);

        addOperator(session(OP1), validAddBody()).andExpect(status().isCreated());
        long oldOperator = jdbcTemplate.queryForObject(
                "SELECT id FROM users WHERE email = ? AND deleted_at IS NULL", Long.class, NEW_OP);
        clock.advance(Duration.ofMinutes(1));
        addOperator(session(OP1), addBody(NEW_OP, "새 운영자", "메일 분실", nextCode(op1Secret)))
                .andExpect(status().isCreated());
        assertThat(count("SELECT count(*) FROM users WHERE id IN (?, ?) AND deleted_at IS NOT NULL",
                oldSignup, oldOperator)).as("전제: 두 계정이 치워졌다").isEqualTo(2);

        // when / then
        for (long id : List.of(oldSignup, oldOperator)) {
            opGet("/users/" + id).andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value("NOT_FOUND"));
        }
    }

    @Test
    @DisplayName("OPS-79c: 기한이 지났지만 아직 치워지지 않은 인증 대기 계정은 목록과 상세에 PENDING으로 보인다")
    void expiredButNotDiscardedPending() throws Exception {
        // 근거: 정책 10.6 제1항
        // given: 기한이 지났지만 치워지지 않은 인증 대기 계정
        long p = signupPending(PENDING_EMAIL);
        clock.advance(Duration.ofHours(24).plusMinutes(1));

        // when / then
        String list = opBody("/users?q=" + q(PENDING_EMAIL));
        assertThat(ids(list, "$.content[*].id")).containsExactly(p);
        assertThat((String) at(list, "$.content[0].status")).isEqualTo("PENDING");

        String detail = opBody("/users/" + p);
        assertThat((String) at(detail, "$.status")).isEqualTo("PENDING");
        assertThat((Object) at(detail, "$.withdrawnAt")).isNull();
    }

    @Test
    @DisplayName("OPS-80: 회원 상세는 소속 그룹(보관 중 포함)과 맡은 스페이스(따로 삭제 포함)를 보이고 비밀값을 내보내지 않는다")
    void userDetail() throws Exception {
        // 근거: 정책 10.6 제1항
        // given: 보관 중인 그룹, 따로 삭제한 스페이스를 가진 회원
        long g2 = createGroup(bob, "G2");
        deleteGroup(bob, g2, "G2");

        long g5 = createGroup(carol, "G5");
        join(g5, carol, bob);
        long s9 = createSpace(carol, g5, "S9");
        assign(carol, s9, bob);
        deleteSpaceTogether(carol, bob, s9);
        // 삭제 동의는 비밀번호 재확인이라 2단계 인증은 마지막에 켠다
        enableTwoFactor(session(BOB));

        // when
        String body = opBody("/users/" + bob);
        // then
        assertThat((String) at(body, "$.email")).isEqualTo(BOB);
        assertThat((String) at(body, "$.workPhone")).isEqualTo("010-1234-5678");
        assertThat((String) at(body, "$.role")).isEqualTo("USER");
        assertThat((String) at(body, "$.status")).isEqualTo("ACTIVE");
        assertThat((Boolean) at(body, "$.twoFactorEnabled")).isTrue();
        assertThat((Boolean) at(body, "$.suspended")).isFalse();
        assertThat((Object) at(body, "$.suspendedAt")).isNull();
        assertThat((Object) at(body, "$.createdAt")).isNotNull();
        assertThat((Object) at(body, "$.withdrawnAt")).isNull();

        List<Map<String, Object>> groups = rows(body, "$.groups");
        assertThat(groups).extracting(group -> ((Number) group.get("id")).longValue()).containsExactlyInAnyOrder(g, g2, g5);
        assertThat(groups.get(0)).containsEntry("name", "G").containsEntry("owner", false)
                .containsEntry("archived", false);
        assertThat(groups.get(1)).containsEntry("owner", true).containsEntry("archived", true);
        assertThat(groups.get(2)).containsEntry("owner", false).containsEntry("archived", false);

        List<Map<String, Object>> spaces = rows(body, "$.assignedSpaces");
        assertThat(spaces).extracting(space -> ((Number) space.get("id")).longValue()).containsExactlyInAnyOrder(s, s9);
        assertThat(spaces.get(0)).containsEntry("groupId", (int) g).containsEntry("archived", false);
        assertThat(spaces.get(1)).containsEntry("groupId", (int) g5).containsEntry("archived", true);

        Map<String, Object> root = at(body, "$");
        assertThat(root).doesNotContainKeys(SECRET_FIELDS.toArray(String[]::new));
    }

    @Test
    @DisplayName("OPS-81: 없는 회원 번호는 404")
    void unknownUser() throws Exception {
        // 근거: 정책 10.6 제1항
        // when / then
        opGet("/users/999999").andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("NOT_FOUND"));
    }
}
