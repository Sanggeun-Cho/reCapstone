package com.back.handover;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.back.support.HandoverTestSupport;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 서명 거부(= 인계 취소)와 긴급 재지정에 의한 취소 (정책 5.4). */
class HandoverRejectTest extends HandoverTestSupport {

    private static final String[] SIGNERS = {BOB, CAROL, ALICE};
    private static final String[] TURNS = {"ASSIGNOR_TURN", "RECEIVER_TURN", "ADMIN_TURN"};

    /** {@code step}번째 단계(0: 인계자, 1: 인수자, 2: 관리자)까지 진행한 bob → carol 인계 */
    private long startToStep(long spaceId, int step) throws Exception {
        long id = startOk(BOB, spaceId, CAROL);
        for (int i = 0; i < step; i++) {
            signOk(SIGNERS[i], id);
        }
        assertThat(stateOf(id)).isEqualTo(TURNS[step]);
        return id;
    }

    @Test
    @DisplayName("HO-20: 각 단계의 서명자가 사유와 함께 거부하면 CANCELED, cancellation={REJECTED, 거부자, 사유, 시각}. 행과 스냅샷 보존, 잠금 해제, carol의 읽기 권한 소멸, bob 문서는 작성 중으로 남아 수정 가능")
    void rejectAtEachStep() throws Exception {
        readyDocument();
        for (int step = 0; step < 3; step++) {
            long id = startToStep(s, step);
            String signer = SIGNERS[step];
            long signerId = new long[] {bob, carol, alice}[step];

            reject(signer, id, "보완이 필요합니다").andExpect(status().isOk())
                    .andExpect(jsonPath("$.status").value("CANCELED"))
                    .andExpect(jsonPath("$.currentSigner").doesNotExist())
                    .andExpect(jsonPath("$.cancellation.reason").value("REJECTED"))
                    .andExpect(jsonPath("$.cancellation.by.id").value(signerId))
                    .andExpect(jsonPath("$.cancellation.rejectionReason").value("보완이 필요합니다"))
                    .andExpect(jsonPath("$.cancellation.at").value(clock.instant().toString()))
                    .andExpect(jsonPath("$.endedAt").value(clock.instant().toString()));

            assertThat(stateOf(id)).as("step %d", step).isEqualTo("CANCELED");
            assertThat(column(id, "cancel_reason")).isEqualTo("REJECTED");
            assertThat(longColumn(id, "canceled_by")).isEqualTo(signerId);
            assertThat(column(id, "snapshot")).isNotBlank();
            assertThat(longColumn(id, "ongoing_receiver_id")).isNull();
            get("/api/v1/spaces/" + s, CAROL).andExpect(status().isNotFound());
            saveOk(currentDocument());
        }
        assertThat(handoverRows(s)).isEqualTo(3);
        upload(BOB, s, file("after.txt", "x")).andExpect(status().is2xxSuccessful());
    }

    @Test
    @DisplayName("HO-20a: carol이 거부한 뒤 carol은 S와 이 인계 상세 모두 404, bob은 상세 200이고 거부 사유가 보인다")
    void visibilityAfterRejection() throws Exception {
        readyDocument();
        long id = startToStep(s, 1);

        reject(CAROL, id, "인수 불가").andExpect(status().isOk());

        get("/api/v1/spaces/" + s, CAROL).andExpect(status().isNotFound());
        get(handoverUrl(id), CAROL).andExpect(status().isNotFound());
        get(handoverUrl(id), BOB).andExpect(status().isOk())
                .andExpect(jsonPath("$.cancellation.rejectionReason").value("인수 불가"));
    }

    @Test
    @DisplayName("HO-20b: 거부 요청에 본인 재확인 정보가 없어도 성공한다 (정책 7.5)")
    void rejectWithoutReauth() throws Exception {
        long id = startByBob();

        post(rejections(id), BOB, body("\"reason\":\"다시 정리\"")).andExpect(status().isOk());

        assertThat(stateOf(id)).isEqualTo("CANCELED");
    }

    @Test
    @DisplayName("HO-21: COMPLETED 인계를 거부하면 409 HANDOVER_ENDED")
    void rejectCompleted() throws Exception {
        long id = completeByBob();

        reject(ALICE, id, "늦은 거부").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("HANDOVER_ENDED"))
                .andExpect(jsonPath("$.detail").value("이미 완료된 인계입니다."));
    }

    @Test
    @DisplayName("HO-22: mallory / dave가 거부하면 404, 비로그인은 401")
    void outsidersCannotReject() throws Exception {
        long id = startByBob();

        reject(MALLORY, id, "x").andExpect(status().isNotFound());
        reject(DAVE, id, "x").andExpect(status().isNotFound());
        reject(ANON, id, "x").andExpect(status().isUnauthorized());
        assertThat(stateOf(id)).isEqualTo("ASSIGNOR_TURN");
    }

    @Test
    @DisplayName("HO-23: 거부·긴급 재지정·기한 만료로 취소된 뒤 bob이 곧바로 다시 시작(인수자 carol / dave)하면 성공. 이전 건은 기록으로 남고 진행 중은 새 건 1개")
    void restartAfterCancellation() throws Exception {
        long rejected = startByBob();
        rejectOk(BOB, rejected);
        long second = startOk(BOB, s, DAVE);
        assertThat(signingRows(s)).isEqualTo(1);

        forceReassignTo(dave);
        forceReassignTo(bob);
        readyDocument();
        long third = startOk(BOB, s, CAROL);
        assertThat(stateOf(second)).isEqualTo("CANCELED");
        assertThat(signingRows(s)).isEqualTo(1);

        passExpiry();
        startOk(BOB, s, DAVE);

        assertThat(stateOf(rejected)).isEqualTo("CANCELED");
        assertThat(column(third, "cancel_reason")).isEqualTo("EXPIRED");
        assertThat(handoverRows(s)).isEqualTo(4);
        assertThat(signingRows(s)).isEqualTo(1);
    }

    @Test
    @DisplayName("HO-24: 사유 없음 / 공백만 / 501자는 400 INVALID_INPUT, 500자는 성공")
    void reasonLength() throws Exception {
        long id = startByBob();

        reject(BOB, id, null).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_INPUT"));
        reject(BOB, id, "   ").andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_INPUT"));
        reject(BOB, id, "가".repeat(501)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
        assertThat(stateOf(id)).isEqualTo("ASSIGNOR_TURN");

        reject(BOB, id, "가".repeat(500)).andExpect(status().isOk());
        assertThat(column(id, "rejection_reason")).hasSize(500);
    }

    @Test
    @DisplayName("HO-28: 각 단계에서 alice가 긴급 재지정(새 담당자 dave / 비움)하면 같은 트랜잭션에서 인계가 CANCELED(FORCED_REASSIGNMENT, by alice). 스냅샷 보존, bob 문서는 FORCED_REASSIGNMENT로 고정, carol의 S 접근 소멸")
    void forcedReassignmentCancels() throws Exception {
        for (int step = 0; step < 3; step++) {
            long space = createSpace(alice, g, "R" + step);
            assign(alice, space, bob);
            readyDocument(BOB, space);
            long documentId = draftId(space);
            long id = startToStep(space, step);

            forceReassign(space, step == 1 ? null : dave);

            assertThat(stateOf(id)).as("step %d", step).isEqualTo("CANCELED");
            assertThat(column(id, "cancel_reason")).isEqualTo("FORCED_REASSIGNMENT");
            assertThat(longColumn(id, "canceled_by")).isEqualTo(alice);
            assertThat(instantColumn(id, "ended_at")).isEqualTo(clock.instant());
            assertThat(column(id, "snapshot")).isNotBlank();
            assertThat(longColumn(id, "ongoing_receiver_id")).isNull();
            assertThat(jdbcTemplate.queryForObject("SELECT frozen_reason FROM handover_document WHERE id = ?",
                    String.class, documentId)).isEqualTo("FORCED_REASSIGNMENT");
            get("/api/v1/spaces/" + space, CAROL).andExpect(status().isNotFound());
        }
    }

    @Test
    @DisplayName("HO-28a: 긴급 재지정(bob → dave) 뒤 bob / carol은 이 인계 상세 404, dave(새 담당자)는 200")
    void visibilityAfterForcedReassignment() throws Exception {
        long id = startByBob();
        signOk(BOB, id);

        forceReassignTo(dave);

        get(handoverUrl(id), BOB).andExpect(status().isNotFound());
        get(handoverUrl(id), CAROL).andExpect(status().isNotFound());
        get(handoverUrl(id), DAVE).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELED"))
                .andExpect(jsonPath("$.cancellation.reason").value("FORCED_REASSIGNMENT"))
                .andExpect(jsonPath("$.cancellation.by.id").value(alice));
    }
}
