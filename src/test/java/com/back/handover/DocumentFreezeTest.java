package com.back.handover;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.back.file.api.FileDto;
import com.back.handover.domain.FrozenReason;
import com.back.space.api.SpaceDto;
import com.back.support.DocumentJson;
import com.back.support.HandoverDocumentTestSupport;
import com.jayway.jsonpath.JsonPath;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 고정 (정책 3.3 제6항, 9.5). */
class DocumentFreezeTest extends HandoverDocumentTestSupport {

    /** bob 문서: 정기 업무(modules[1])에 f1, 진행 중인 일(modules[2])에 폴더 F/sub 첨부, f2 제외. 업무 개요에 내용 */
    private DocumentJson bobDocument() throws Exception {
        driveFixture();
        return saveOk(blankDocument().set(0, "summary", "정산 업무")
                .attach(1, f1).attach(2, folderSub).exclude(f2, "개인 메모"));
    }

    private String frozenBody(String email, long documentId) throws Exception {
        return get(docs(s) + "/" + documentId, email).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
    }

    private long frozenId() {
        return count("SELECT id FROM handover_document WHERE space_id = ? AND status = 'FROZEN'", s);
    }

    @Test
    @DisplayName("FRZ-01: 긴급 재지정(bob → carol)하면 bob 문서가 FROZEN·FORCED_REASSIGNMENT·frozenAt 기록, 스냅샷에 첨부·제외 정보와 폴더 하위 파일, 연결 행 삭제")
    void freezeOnForcedReassignment() throws Exception {
        DocumentJson doc = bobDocument();
        long documentId = draftId(s);

        forceReassign(s, carol);

        assertThat(jdbcTemplate.queryForObject("SELECT status FROM handover_document WHERE id = ?", String.class,
                documentId)).isEqualTo("FROZEN");
        assertThat(jdbcTemplate.queryForObject("SELECT frozen_reason FROM handover_document WHERE id = ?",
                String.class, documentId)).isEqualTo("FORCED_REASSIGNMENT");
        assertThat(jdbcTemplate.queryForObject("SELECT frozen_at FROM handover_document WHERE id = ?",
                java.sql.Timestamp.class, documentId).toInstant()).isEqualTo(clock.instant());
        assertThat(attachmentRows(documentId)).isZero();
        assertThat(exclusionRows(documentId)).isZero();

        String body = frozenBody(ALICE, documentId);
        String snapshot = "$.snapshot";
        assertThat(JsonPath.<String>read(body, snapshot + ".modules[0].data.summary")).isEqualTo("정산 업무");
        assertThat(JsonPath.<List<String>>read(body, snapshot + ".modules[*].id")).containsExactlyElementsOf(doc.ids());
        String file = snapshot + ".modules[1].attachments[0]";
        assertThat(JsonPath.<Integer>read(body, file + ".itemId").longValue()).isEqualTo(f1);
        assertThat(JsonPath.<String>read(body, file + ".kind")).isEqualTo("FILE");
        assertThat(JsonPath.<String>read(body, file + ".name")).isEqualTo("f1.txt");
        assertThat(JsonPath.<String>read(body, file + ".path")).isEqualTo("/f1.txt");
        assertThat(JsonPath.<Integer>read(body, file + ".size")).isEqualTo(3);
        assertThat(JsonPath.<String>read(body, file + ".contentType")).isEqualTo(item(f1).getContentType());
        String folder = snapshot + ".modules[2].attachments[0]";
        assertThat(JsonPath.<String>read(body, folder + ".kind")).isEqualTo("FOLDER");
        assertThat(JsonPath.<String>read(body, folder + ".path")).isEqualTo("/F/sub");
        assertThat(JsonPath.<List<String>>read(body, folder + ".files[*].path")).containsExactly("/F/sub/f3.txt");
        String exclusion = snapshot + ".exclusions[0]";
        assertThat(JsonPath.<Integer>read(body, exclusion + ".itemId").longValue()).isEqualTo(f2);
        assertThat(JsonPath.<String>read(body, exclusion + ".path")).isEqualTo("/F/f2.txt");
        assertThat(JsonPath.<Integer>read(body, exclusion + ".size")).isEqualTo(3);
        assertThat(JsonPath.<String>read(body, exclusion + ".reason")).isEqualTo("개인 메모");
        assertThat(JsonPath.<String>read(body, exclusion + ".markedBy.name")).isEqualTo("밥");
    }

    @Test
    @DisplayName("FRZ-02: 고정 뒤 새 담당자 carol의 작성 중 문서 조회는 404 HANDOVER_DOCUMENT_NOT_CREATED, 생성은 201")
    void newAssigneeStartsFresh() throws Exception {
        bobDocument();
        forceReassign(s, carol);

        get(current(s), CAROL).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("HANDOVER_DOCUMENT_NOT_CREATED"));
        createBlank(CAROL, s).andExpect(status().isCreated());
    }

    @Test
    @DisplayName("FRZ-03: 고정 뒤 carol·alice의 목록에 bob 문서가 frozen으로 나온다(작성자 bob, \"인계 없이 종료\"), 고정 문서도 조회된다")
    void frozenListed() throws Exception {
        bobDocument();
        forceReassign(s, carol);
        long documentId = frozenId();

        for (String email : List.of(CAROL, ALICE)) {
            String body = get(docs(s), email).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
            assertThat(JsonPath.<Object>read(body, "$.current")).isNull();
            assertThat(JsonPath.<Integer>read(body, "$.frozen[0].id").longValue()).isEqualTo(documentId);
            assertThat(JsonPath.<String>read(body, "$.frozen[0].author.name")).isEqualTo("밥");
            assertThat(JsonPath.<String>read(body, "$.frozen[0].frozenReason")).isEqualTo("FORCED_REASSIGNMENT");
            assertThat(JsonPath.<String>read(frozenBody(email, documentId), "$.status")).isEqualTo("FROZEN");
        }
    }

    @Test
    @DisplayName("FRZ-04: 고정 뒤 f1 이름을 바꾸고 F를 영구 삭제해도 고정 문서 조회 결과는 그대로다")
    void snapshotIsStable() throws Exception {
        bobDocument();
        forceReassign(s, carol);
        long documentId = frozenId();
        String before = frozenBody(ALICE, documentId);

        as(carol, () -> fileService.rename(carol, s, f1, new FileDto.RenameReq("바뀐 이름.txt")));
        as(carol, () -> fileService.trash(carol, s, folderF));
        as(carol, () -> {
            trashService.purge(carol, s, folderF);
            return null;
        });

        assertThat(frozenBody(ALICE, documentId)).isEqualTo(before);
    }

    @Test
    @DisplayName("FRZ-05: 긴급 재지정으로 담당자를 비워도 작성 중 문서가 고정되고 alice는 조회할 수 있다")
    void freezeWhenVacated() throws Exception {
        bobDocument();

        forceReassign(s, null);

        frozenBody(ALICE, frozenId());
    }

    @Test
    @DisplayName("FRZ-06: bob이 문서를 만들지 않았으면 고정할 문서 없이 긴급 재지정이 성공한다")
    void nothingToFreeze() throws Exception {
        post("/api/v1/spaces/" + s + "/forced-reassignment", ALICE,
                "{\"userId\":" + carol + ",\"reason\":\"연락 두절\"}").andExpect(status().isOk());

        assertThat(count("SELECT count(*) FROM handover_document")).isZero();
    }

    @Test
    @DisplayName("FRZ-07: 휴지통에 있는 첨부 항목은 고정 문서의 스냅샷에서 빠진다")
    void trashedAttachmentIsLeftOut() throws Exception {
        bobDocument();
        trash(f1);

        forceReassign(s, carol);

        assertThat(JsonPath.<List<Object>>read(frozenBody(ALICE, frozenId()), "$.snapshot.modules[1].attachments"))
                .isEmpty();
    }

    @Test
    @DisplayName("FRZ-08: freeze(S, HANDOVER_COMPLETED, handoverId)를 직접 부르면 frozenReason=HANDOVER_COMPLETED, handover_id가 기록된다")
    void freezeOnHandoverCompleted() throws Exception {
        bobDocument();
        long documentId = draftId(s);

        long handoverId = completedHandoverRow(s);
        long frozen = as(alice, () -> freezer.freeze(s, FrozenReason.HANDOVER_COMPLETED, handoverId)).orElseThrow();

        assertThat(frozen).isEqualTo(documentId);
        assertThat(jdbcTemplate.queryForObject("SELECT frozen_reason FROM handover_document WHERE id = ?",
                String.class, documentId)).isEqualTo("HANDOVER_COMPLETED");
        assertThat(count("SELECT handover_id FROM handover_document WHERE id = ?", documentId)).isEqualTo(handoverId);
    }

    @Test
    @DisplayName("FRZ-09: 긴급 재지정 트랜잭션이 고정 뒤에 실패하면 문서는 DRAFT로 남는다 (같은 트랜잭션)")
    void rollbackKeepsDraft() throws Exception {
        bobDocument();
        long documentId = draftId(s);

        assertThatThrownBy(() -> as(alice, () -> transactionTemplate.execute(status -> {
            spaceService.forceReassign(alice, s, new SpaceDto.ForcedReassignmentReq(carol, "연락 두절"));
            throw new IllegalStateException("재지정 뒤 실패");
        }))).isInstanceOf(IllegalStateException.class);

        assertThat(jdbcTemplate.queryForObject("SELECT status FROM handover_document WHERE id = ?", String.class,
                documentId)).isEqualTo("DRAFT");
        assertThat(attachmentRows(documentId)).isEqualTo(2);
    }

    @Test
    @DisplayName("FRZ-10: 고정 문서를 인수자 carol(대역)과 이전 담당자 bob이 조회하면 둘 다 404")
    void frozenHiddenFromReceiverAndFormerAssignee() throws Exception {
        bobDocument();
        forceReassign(s, dave);
        long documentId = frozenId();
        handoverStatus.start(s, g, dave, carol);

        get(docs(s) + "/" + documentId, CAROL).andExpect(status().isNotFound());
        get(docs(s) + "/" + documentId, BOB).andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("FRZ-11: 고정 문서의 작성자가 탈퇴하면 목록의 author.withdrawn=true")
    void withdrawnAuthor() throws Exception {
        bobDocument();
        forceReassign(s, carol);
        jdbcTemplate.update("UPDATE users SET deleted_at = ? WHERE id = ?", java.sql.Timestamp.from(Instant.now()), bob);

        String body = get(docs(s), ALICE).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();

        assertThat(JsonPath.<Boolean>read(body, "$.frozen[0].author.withdrawn")).isTrue();
    }

    @Test
    @DisplayName("FRZ-12: 고정 문서의 첨부 파일이 아직 있으면 그 itemId로 S3 내려받기 주소를 받을 수 있다 (200)")
    void downloadFrozenAttachment() throws Exception {
        bobDocument();
        forceReassign(s, carol);
        Number itemId = JsonPath.read(frozenBody(CAROL, frozenId()), "$.snapshot.modules[1].attachments[0].itemId");

        post("/api/v1/spaces/" + s + "/files/" + itemId + "/download-url", CAROL, "{\"disposition\":\"ATTACHMENT\"}")
                .andExpect(status().isOk());
    }
}
