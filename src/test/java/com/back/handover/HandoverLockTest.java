package com.back.handover;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.back.support.DocumentJson;
import com.back.support.HandoverTestSupport;
import java.sql.Timestamp;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.ResultActions;

/**
 * 인계 진행 중 잠금 (정책 5.2). S3·S4가 대역으로 확인한 잠금을 실제 인계로 다시 확인한다.
 * 픽스처: S에 파일 f, 폴더 D가 있고 bob의 문서는 시작 전 확인을 통과한다.
 */
class HandoverLockTest extends HandoverTestSupport {

    private long f;
    private long d;
    private DocumentJson doc;

    @BeforeEach
    void setUpSpace() throws Exception {
        f = uploadOne(null, "f.txt", "x");
        d = folder(null, "D");
        doc = readyDocument().attach(0, f).attach(0, d);
        doc = saveOk(doc);
    }

    private static void expectLocked(ResultActions result) throws Exception {
        result.andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("HANDOVER_IN_PROGRESS"));
    }

    /** 각 단계(인계자·인수자·관리자 차례)에서 같은 확인을 한다. */
    private void atEachStep(ThrowingRunnable check) throws Exception {
        long id = startOk(BOB, s, CAROL);
        check.run();
        signOk(BOB, id);
        check.run();
        signOk(CAROL, id);
        check.run();
    }

    @Test
    @DisplayName("HO-30: 파일 업로드 / 이름 변경 / 삭제 / 이동은 409 HANDOVER_IN_PROGRESS")
    void fileWritesLocked() throws Exception {
        atEachStep(() -> {
            expectLocked(upload(BOB, s, file("a.txt", "x")));
            expectLocked(patch(items(s) + "/" + f, BOB, body("\"name\":\"g.txt\"")));
            expectLocked(delete(items(s) + "/" + f, BOB));
            expectLocked(post(items(s) + "/" + f + "/move", BOB, body("\"targetFolderId\":" + d)));
        });
        assertThat(item(f).getName()).isEqualTo("f.txt");
        assertThat(item(f).isTrashed()).isFalse();
    }

    @Test
    @DisplayName("HO-31: 폴더 생성 / 이름 변경 / 삭제 / 이동은 409")
    void folderWritesLocked() throws Exception {
        long e = folder(null, "E");
        doc = saveOk(doc.attach(0, e));
        atEachStep(() -> {
            expectLocked(post("/api/v1/spaces/" + s + "/folders", BOB, body("\"name\":\"X\"")));
            expectLocked(patch(items(s) + "/" + d, BOB, body("\"name\":\"D2\"")));
            expectLocked(delete(items(s) + "/" + d, BOB));
            expectLocked(post(items(s) + "/" + e + "/move", BOB, body("\"targetFolderId\":" + d)));
        });
        assertThat(item(d).getName()).isEqualTo("D");
    }

    @Test
    @DisplayName("HO-31a: 휴지통 조회·복구·영구 삭제·비우기는 409 (휴지통 항목은 시작 뒤 DB로 만든다: 시작하려면 휴지통이 비어야 한다)")
    void trashLocked() throws Exception {
        atEachStep(() -> {
            jdbcTemplate.update("UPDATE drive_item SET trashed_at = ?, trashed_by = ? WHERE id = ?",
                    Timestamp.from(clock.instant()), bob, f);
            expectLocked(get(trashUrl(s), BOB));
            expectLocked(post(trashUrl(s) + "/" + f + "/restore", BOB, null));
            expectLocked(delete(trashUrl(s) + "/" + f, BOB));
            expectLocked(delete(trashUrl(s), BOB));
            jdbcTemplate.update("UPDATE drive_item SET trashed_at = NULL, trashed_by = NULL WHERE id = ?", f);
        });
    }

    @Test
    @DisplayName("HO-32: 스페이스 이름 변경 / 삭제 요청 / 담당자 지정은 409")
    void spaceWritesLocked() throws Exception {
        atEachStep(() -> {
            expectLocked(patch("/api/v1/spaces/" + s, ALICE, body("\"name\":\"S-new\"")));
            expectLocked(post("/api/v1/spaces/" + s + "/deletion-request", ALICE, body(REAUTH)));
            expectLocked(post("/api/v1/spaces/" + s + "/deletion-request", BOB, body(REAUTH)));
            expectLocked(put("/api/v1/spaces/" + s + "/assignee", ALICE, body("\"userId\":" + dave)));
        });
    }

    @Test
    @DisplayName("HO-33: 인계 완료·거부·만료 후에는 같은 작업이 성공한다 (새 담당자 또는 bob)")
    void unlockedAfterEnd() throws Exception {
        long rejected = startOk(BOB, s, CAROL);
        rejectOk(BOB, rejected);
        patch(items(s) + "/" + f, BOB, body("\"name\":\"g.txt\"")).andExpect(status().isOk());

        startOk(BOB, s, CAROL);
        passExpiry();
        patch(items(s) + "/" + f, BOB, body("\"name\":\"h.txt\"")).andExpect(status().isOk());
        patch("/api/v1/spaces/" + s, ALICE, body("\"name\":\"S-expired\"")).andExpect(status().isOk());

        long completed = startOk(BOB, s, CAROL);
        signOk(BOB, completed);
        signOk(CAROL, completed);
        signOk(ALICE, completed);
        patch(items(s) + "/" + f, CAROL, body("\"name\":\"i.txt\"")).andExpect(status().isOk());
        post("/api/v1/spaces/" + s + "/folders", CAROL, body("\"name\":\"New\"")).andExpect(status().isCreated());
        patch("/api/v1/spaces/" + s, ALICE, body("\"name\":\"S-done\"")).andExpect(status().isOk());
    }

    @Test
    @DisplayName("HO-34: 인계 중에는 bob이 인수인계서를 저장·불러오기 할 수 없다 (409 HANDOVER_IN_PROGRESS)")
    void documentLocked() throws Exception {
        atEachStep(() -> {
            DocumentJson current = currentDocument();
            expectLocked(save(BOB, s, current));
            expectLocked(post(importUrl(s), BOB, "{\"version\":" + current.version() + ",\"source\":\"BLANK\"}"));
        });
    }

    @Test
    @DisplayName("HO-35: 인계 중에는 alice가 그룹을 삭제할 수 없다 (409 HANDOVER_IN_PROGRESS)")
    void groupDeletionLocked() throws Exception {
        atEachStep(() -> expectLocked(
                post("/api/v1/groups/" + g + "/deletion", ALICE, body("\"confirmName\":\"G\"," + REAUTH))));
    }

    @Test
    @DisplayName("HO-36: carol의 그룹 이탈 / alice의 carol 제거 / bob 제거는 409 MEMBER_HAS_RESPONSIBILITY")
    void partiesCannotLeave() throws Exception {
        atEachStep(() -> {
            delete("/api/v1/groups/" + g + "/members/me", CAROL).andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value("MEMBER_HAS_RESPONSIBILITY"));
            delete("/api/v1/groups/" + g + "/members/" + carol, ALICE).andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value("MEMBER_HAS_RESPONSIBILITY"));
            delete("/api/v1/groups/" + g + "/members/" + bob, ALICE).andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value("MEMBER_HAS_RESPONSIBILITY"));
        });
    }

    @Test
    @DisplayName("HO-37: 인계 중 carol이 탈퇴하면 409 WITHDRAWAL_BLOCKED, reasons에 HANDOVER_PARTY")
    void receiverCannotWithdraw() throws Exception {
        atEachStep(() -> withdraw(CAROL).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("WITHDRAWAL_BLOCKED"))
                .andExpect(jsonPath("$.reasons", contains("HANDOVER_PARTY"))));
    }

    @Test
    @DisplayName("HO-37a: 인계가 취소된 뒤에는 carol이 탈퇴할 수 있다")
    void receiverWithdrawsAfterCancellation() throws Exception {
        long id = startOk(BOB, s, CAROL);
        rejectOk(BOB, id);

        withdraw(CAROL).andExpect(status().isNoContent());
    }

    @Test
    @DisplayName("HO-38: 인계 중 alice가 dave에게 OWNER를 양도할 수 있다 (막지 않음)")
    void ownerTransferAllowed() throws Exception {
        startOk(BOB, s, CAROL);

        post("/api/v1/groups/" + g + "/owner-transfer", ALICE, body("\"userId\":" + dave + "," + REAUTH))
                .andExpect(status().isOk());
        assertThat(count("SELECT owner_id FROM groups WHERE id = ?", g)).isEqualTo(dave);
    }

    private ResultActions withdraw(String email) throws Exception {
        return post("/api/v1/users/me/withdrawal", email, body("\"password\":\"" + PASSWORD + "\""));
    }
}
