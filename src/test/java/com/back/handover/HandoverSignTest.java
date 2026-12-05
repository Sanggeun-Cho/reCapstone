package com.back.handover;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.back.common.error.ErrorCode;
import com.back.group.api.GroupDto;
import com.back.support.HandoverTestSupport;
import com.jayway.jsonpath.JsonPath;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 서명과 완료 처리 (정책 5.3). */
class HandoverSignTest extends HandoverTestSupport {

    private static final int ROUNDS = 3;

    private void transferOwner(String fromEmail, long groupId, long to) throws Exception {
        post("/api/v1/groups/" + groupId + "/owner-transfer", fromEmail, body("\"userId\":" + to + "," + REAUTH))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("HO-12: ADMIN_TURN에서 alice가 서명하면 COMPLETED, 담당자 carol, 변경 이력 HANDOVER(bob → carol, 실행자 alice), bob 문서 고정(handover_id 연결), 잠금 해제. bob은 이후 S와 기록 모두 404")
    void complete() throws Exception {
        long id = toAdminTurn();
        long documentId = draftId(s);

        signOk(ALICE, id);

        assertThat(stateOf(id)).isEqualTo("COMPLETED");
        assertThat(instantColumn(id, "ended_at")).isEqualTo(clock.instant());
        assertThat(longColumn(id, "admin_signer_id")).isEqualTo(alice);
        assertThat(longColumn(id, "ongoing_receiver_id")).isNull();
        assertThat(assigneeOf(s)).isEqualTo(carol);
        assertThat(count("SELECT count(*) FROM assignment_change WHERE space_id = ? AND type = 'HANDOVER' "
                + "AND from_user_id = ? AND to_user_id = ? AND actor_id = ? AND reason IS NULL", s, bob, carol, alice))
                .isEqualTo(1);
        assertThat(jdbcTemplate.queryForObject("SELECT frozen_reason FROM handover_document WHERE id = ?",
                String.class, documentId)).isEqualTo("HANDOVER_COMPLETED");
        assertThat(count("SELECT handover_id FROM handover_document WHERE id = ?", documentId)).isEqualTo(id);
        get("/api/v1/spaces/" + s, BOB).andExpect(status().isNotFound());
        get(handoverUrl(id), BOB).andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("HO-12a: 문서 고정이 실패하면 5xx이고 전부 되돌려진다: ADMIN_TURN 유지, 담당자 bob, 변경 이력 0행, 문서 작성 중")
    void completionIsAtomic() throws Exception {
        long id = toAdminTurn();
        long documentId = draftId(s);

        withFailingUpdate("handover_document", "NEW.status = 'FROZEN'",
                () -> sign(ALICE, id).andExpect(status().is5xxServerError()));

        assertThat(stateOf(id)).isEqualTo("ADMIN_TURN");
        assertThat(longColumn(id, "admin_signer_id")).isNull();
        assertThat(assigneeOf(s)).isEqualTo(bob);
        assertThat(assignmentChanges(s, "HANDOVER")).isZero();
        assertThat(jdbcTemplate.queryForObject("SELECT status FROM handover_document WHERE id = ?", String.class,
                documentId)).isEqualTo("DRAFT");
    }

    @Test
    @DisplayName("HO-12b: 완료 뒤 carol이 작성 중 문서를 조회하면 404 HANDOVER_DOCUMENT_NOT_CREATED (미리 만들지 않음)")
    void receiverDocumentNotPrecreated() throws Exception {
        completeByBob();

        get(current(s), CAROL).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("HANDOVER_DOCUMENT_NOT_CREATED"));
    }

    @Test
    @DisplayName("HO-17: alice(OWNER)가 S2의 담당자를 겸하고 dave에게 시작하면 ASSIGNOR_TURN과 ADMIN_TURN에서 각각 서명한다. 첫 서명 뒤 RECEIVER_TURN")
    void ownerAsAssignor() throws Exception {
        assign(alice, s2, alice);
        readyDocument(ALICE, s2);
        long id = startOk(ALICE, s2, DAVE);

        signOk(ALICE, id);
        assertThat(stateOf(id)).isEqualTo("RECEIVER_TURN");
        signOk(DAVE, id);
        signOk(ALICE, id);

        assertThat(stateOf(id)).isEqualTo("COMPLETED");
        assertThat(assigneeOf(s2)).isEqualTo(dave);
    }

    @Test
    @DisplayName("HO-17a: bob이 alice(OWNER)를 인수자로 시작하면 alice가 RECEIVER_TURN과 ADMIN_TURN에서 각각 서명하고, 서명 기록 2건이 모두 alice")
    void ownerAsReceiver() throws Exception {
        readyDocument();
        long id = startOk(BOB, s, ALICE);
        signOk(BOB, id);

        signOk(ALICE, id);
        assertThat(stateOf(id)).isEqualTo("ADMIN_TURN");
        String body = signOk(ALICE, id);

        assertThat(JsonPath.<List<String>>read(body, "$.signatures[*].step"))
                .containsExactly("ASSIGNOR", "RECEIVER", "ADMIN");
        assertThat(JsonPath.<List<Integer>>read(body, "$.signatures[1:].signer.id"))
                .containsExactly((int) alice, (int) alice);
        assertThat(stateOf(id)).isEqualTo("COMPLETED");
    }

    @Test
    @DisplayName("HO-19: 완료 뒤 carol(새 담당자)은 파일 업로드와 문서 생성을 할 수 있다")
    void newAssigneeWrites() throws Exception {
        completeByBob();

        upload(CAROL, s, file("c.txt", "c")).andExpect(status().is2xxSuccessful());
        createBlank(CAROL, s).andExpect(status().isCreated());
    }

    @Test
    @DisplayName("HO-19c: 서명 재확인을 5회 연속 실패하면 계정이 잠기고(정책 7.2) 인계 상태는 변하지 않는다")
    void reauthLockout() throws Exception {
        long id = startByBob();
        String wrong = body("\"reauth\":{\"password\":\"wrong-password-1\"}");

        for (int i = 0; i < 4; i++) {
            post(signatures(id), BOB, wrong).andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("REAUTH_FAILED"));
        }
        post(signatures(id), BOB, wrong).andExpect(jsonPath("$.code").value("ACCOUNT_LOCKED"));

        login(BOB, PASSWORD).andExpect(status().isLocked());
        assertThat(stateOf(id)).isEqualTo("ASSIGNOR_TURN");
        assertThat(instantColumn(id, "assignor_signed_at")).isNull();
    }

    @Test
    @DisplayName("HO-19d: ASSIGNOR_TURN에서 carol이 틀린 비밀번호로 서명하면 409 HANDOVER_NOT_YOUR_TURN, 재확인 실패 횟수가 늘지 않는다 (차례 확인이 재확인보다 먼저)")
    void turnCheckedBeforeReauth() throws Exception {
        long id = startByBob();
        String wrong = body("\"reauth\":{\"password\":\"wrong-password-1\"}");

        for (int i = 0; i < 5; i++) {
            post(signatures(id), CAROL, wrong).andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value("HANDOVER_NOT_YOUR_TURN"));
        }

        login(CAROL, PASSWORD).andExpect(status().isOk());
        assertThat(stateOf(id)).isEqualTo("ASSIGNOR_TURN");
    }

    @Test
    @DisplayName("HO-27: RECEIVER_TURN에서 alice가 dave에게 OWNER를 양도하면, ADMIN_TURN에서 alice는 404이고 dave가 서명해 완료된다(관리자 서명자 dave)")
    void ownerChangesDuringHandover() throws Exception {
        long id = startByBob();
        signOk(BOB, id);
        transferOwner(ALICE, g, dave);
        signOk(CAROL, id);

        sign(ALICE, id).andExpect(status().isNotFound());
        signOk(DAVE, id);

        assertThat(stateOf(id)).isEqualTo("COMPLETED");
        assertThat(longColumn(id, "admin_signer_id")).isEqualTo(dave);
    }

    @Test
    @DisplayName("HO-27a: ASSIGNOR_TURN에서 alice가 carol(인수자)에게 OWNER를 양도하면 carol이 RECEIVER_TURN과 ADMIN_TURN에서 각각 서명한다")
    void receiverBecomesOwner() throws Exception {
        long id = startByBob();
        transferOwner(ALICE, g, carol);
        signOk(BOB, id);

        signOk(CAROL, id);
        assertThat(stateOf(id)).isEqualTo("ADMIN_TURN");
        signOk(CAROL, id);

        assertThat(stateOf(id)).isEqualTo("COMPLETED");
        assertThat(longColumn(id, "admin_signer_id")).isEqualTo(carol);
    }

    @Test
    @DisplayName("HO-27b: ADMIN_TURN에서 alice의 서명과 dave로의 양도가 동시에 오면 직렬화된다. 서명이 먼저면 서명자 alice로 완료, 양도가 먼저면 서명 404이고 ADMIN_TURN 유지")
    void adminSignVersusTransfer() throws Exception {
        for (int round = 0; round < ROUNDS; round++) {
            long group = createGroup(alice, "T" + round);
            join(group, alice, bob);
            join(group, alice, carol);
            join(group, alice, dave);
            long space = createSpace(alice, group, "S");
            assign(alice, space, bob);
            readyDocument(BOB, space);
            long id = startOk(BOB, space, CAROL);
            signOk(BOB, id);
            signOk(CAROL, id);

            List<Outcome> outcomes = race(
                    () -> signAs(alice, id),
                    () -> as(alice, () -> groupService.transferOwner(alice, group, new GroupDto.TransferReq(dave,
                            new com.back.auth.api.AuthDto.ReauthReq(PASSWORD, null)))));

            assertThat(outcomes.get(1).succeeded()).as("round %d: 양도는 항상 성공", round).isTrue();
            if (outcomes.get(0).succeeded()) {
                assertThat(stateOf(id)).as("round %d", round).isEqualTo("COMPLETED");
                assertThat(longColumn(id, "admin_signer_id")).isEqualTo(alice);
            } else {
                assertThat(outcomes.get(0).error()).as("round %d", round).isEqualTo(ErrorCode.NOT_FOUND);
                assertThat(stateOf(id)).as("round %d", round).isEqualTo("ADMIN_TURN");
            }
        }
    }
}
