package com.back.group;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.back.support.GroupTestSupport;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.ResultActions;

/**
 * 탈퇴와 그룹의 연동 (정책 7.8). S1의 {@code WithdrawalApiTest}에 이어지는 케이스다.
 */
class GroupWithdrawalApiTest extends GroupTestSupport {

    private static final String OWNER_DETAIL = "OWNER인 그룹이 있습니다. 먼저 다른 멤버에게 양도하세요.";
    private static final String ASSIGNEE_DETAIL =
            "담당 중인 스페이스가 있습니다. 먼저 인계하거나 긴급 재지정으로 담당에서 벗어나세요.";
    private static final String HANDOVER_PARTY_DETAIL = "진행 중인 인계가 있습니다. 인계가 완료되거나 취소된 뒤 탈퇴하세요.";

    @Test
    @DisplayName("USER-05: OWNER와 담당자는 탈퇴할 수 없고, 응답에 그 사유가 담긴다")
    void ownerAndAssigneeBlocked() throws Exception {
        withdraw(ALICE)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("WITHDRAWAL_BLOCKED"))
                .andExpect(jsonPath("$.reasons", contains("OWNER")));
        withdraw(BOB)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.reasons", contains("ASSIGNEE")));
        assertThat(count("SELECT count(*) FROM users WHERE id IN (?, ?) AND deleted_at IS NULL", alice, bob))
                .isEqualTo(2);
    }

    @Test
    @DisplayName("USER-05: OWNER이면서 담당자이면 두 사유가 모두 담긴다")
    void bothReasons() throws Exception {
        assign(alice, s2, alice);
        withdraw(ALICE).andExpect(jsonPath("$.reasons", contains("OWNER", "ASSIGNEE")));
    }

    @Test
    @DisplayName("USER-05 (WD-01, WD-06): 진행 중인 인계의 인수자는 탈퇴할 수 없고, 세션과 그룹 멤버 행이 그대로 남는다")
    void receiverBlocked() throws Exception {
        handoverStatus.start(s, g, bob, carol);

        withdraw(CAROL)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("WITHDRAWAL_BLOCKED"))
                .andExpect(jsonPath("$.reasons", contains("HANDOVER_PARTY")))
                .andExpect(jsonPath("$.detail").value(HANDOVER_PARTY_DETAIL));

        get("/api/v1/users/me", CAROL).andExpect(status().isOk());
        assertThat(count("SELECT count(*) FROM group_member WHERE group_id = ? AND user_id = ?", g, carol)).isOne();
        assertThat(count("SELECT count(*) FROM users WHERE id = ? AND deleted_at IS NULL", carol)).isOne();
    }

    @Test
    @DisplayName("USER-05 (WD-02): 담당자이면서 인계자이면 두 사유가 담기고, 문구는 담당자 문구다")
    void giverBlockedWithBothReasons() throws Exception {
        handoverStatus.start(s, g, bob, carol);

        withdraw(BOB)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.reasons", contains("ASSIGNEE", "HANDOVER_PARTY")))
                .andExpect(jsonPath("$.detail").value(ASSIGNEE_DETAIL));
    }

    @Test
    @DisplayName("USER-05 (WD-03): OWNER이면서 인계 당사자이면 두 사유가 담기고, 문구는 OWNER 문구다")
    void ownerAndPartyBlocked() throws Exception {
        handoverStatus.start(s, g, bob, alice);

        withdraw(ALICE)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.reasons", contains("OWNER", "HANDOVER_PARTY")))
                .andExpect(jsonPath("$.detail").value(OWNER_DETAIL));
    }

    @Test
    @DisplayName("USER-05 (WD-04): 인계가 끝나 당사자가 아니게 되면 탈퇴할 수 있다")
    void receiverWithdrawsAfterHandoverEnds() throws Exception {
        handoverStatus.start(s, g, bob, carol);
        withdraw(CAROL).andExpect(status().isConflict());

        handoverStatus.reset(); // 인계 완료나 취소를 흉내 낸다

        withdraw(CAROL).andExpect(status().isNoContent());
    }

    @Test
    @DisplayName("USER-07 (WD-07): 다른 사람의 인계가 진행 중이어도 당사자가 아니면 탈퇴할 수 있다")
    void nonPartyWithdrawsDuringOthersHandover() throws Exception {
        handoverStatus.start(s, g, bob, carol);

        withdraw(DAVE).andExpect(status().isNoContent());
    }

    @Test
    @DisplayName("USER-07 (S2): 멤버가 탈퇴하면 그룹에서 빠지고 본인이 실행자인 LEFT 이력이 남는다")
    void memberLeavesGroupsOnWithdrawal() throws Exception {
        long h = createGroup(carol, "H");
        join(h, carol, dave);

        withdraw(DAVE).andExpect(status().isNoContent());

        assertThat(count("SELECT count(*) FROM group_member WHERE user_id = ?", dave)).isZero();
        assertThat(count("""
                SELECT count(*) FROM group_member_history
                WHERE user_id = ? AND type = 'LEFT' AND actor_id = ? AND group_id IN (?, ?)
                """, dave, dave, g, h)).isEqualTo(2);
    }

    @Test
    @DisplayName("PURGE-08: 보관 중인 그룹의 OWNER 지위는 탈퇴를 막지 않는다")
    void archivedOwnershipDoesNotBlock() throws Exception {
        long h = createGroup(mallory, "H");
        post("/api/v1/groups/" + h + "/deletion", MALLORY, body("\"confirmName\":\"H\"," + REAUTH))
                .andExpect(status().isNoContent());

        withdraw(MALLORY).andExpect(status().isNoContent());
        // 보관 중인 그룹의 멤버 행은 영구 삭제 때까지 남는다
        assertThat(count("SELECT count(*) FROM group_member WHERE group_id = ? AND user_id = ?", h, mallory)).isOne();
    }

    @Test
    @DisplayName("PURGE-08: 보관 중인 스페이스의 담당은 탈퇴를 막지 않는다")
    void archivedAssignmentDoesNotBlock() throws Exception {
        long s3 = createSpace(alice, g, "S3");
        assign(alice, s3, dave);
        jdbcTemplate.update("UPDATE space SET deleted_at = now() WHERE id = ?", s3);

        withdraw(DAVE).andExpect(status().isNoContent());
    }

    @Test
    @DisplayName("정책 2.6 제4항: 보관 중인 그룹의 멤버(담당자 포함)가 탈퇴하면, 그룹을 복구해도 멤버와 담당자로 다시 나오지 않는다")
    void withdrawnMemberNotRestored() throws Exception {
        post("/api/v1/groups/" + g + "/deletion", ALICE, body("\"confirmName\":\"G\"," + REAUTH))
                .andExpect(status().isNoContent());

        withdraw(BOB).andExpect(status().isNoContent());
        withdraw(DAVE).andExpect(status().isNoContent());
        // 복구는 운영자가 DB에서 한다 (정책 2.6 제2항, PURGE-04와 같은 방식)
        jdbcTemplate.update("UPDATE groups SET deleted_at = NULL WHERE id = ?", g);

        get("/api/v1/groups/" + g + "/members", ALICE)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].userId", containsInAnyOrder((int) alice, (int) carol)));
        get("/api/v1/spaces/" + s, ALICE)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.assignee").value(nullValue()));
        assertThat(count("""
                SELECT count(*) FROM group_member_history
                WHERE group_id = ? AND type = 'LEFT' AND user_id = actor_id AND user_id IN (?, ?)
                """, g, bob, dave)).isEqualTo(2);
    }

    private ResultActions withdraw(String email) throws Exception {
        return post("/api/v1/users/me/withdrawal", email, body("\"password\":\"" + PASSWORD + "\""));
    }
}
