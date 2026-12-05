package com.back.support;

import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.back.file.api.FileDto;
import com.back.handover.application.HandoverDocumentFreezer;
import com.back.handover.domain.FrozenReason;
import com.back.space.api.SpaceDto;
import com.jayway.jsonpath.JsonPath;
import java.util.List;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.ResultActions;

/**
 * 인수인계서 테스트 베이스. 그룹·파일 픽스처(bob이 S의 담당자) 위에 문서 요청 도우미와 S3 드라이브 픽스처를 둔다.
 * <p>
 * 드라이브 픽스처({@link #driveFixture()}): S에 폴더 {@code F}(그 아래 {@code F/sub}), 파일 {@code f1}(최상위), {@code f2}(F 안),
 * {@code f3}(F/sub 안). 파일 이름은 {@code f1.txt}처럼 확장자를 붙인다.
 */
public abstract class HandoverDocumentTestSupport extends FileTestSupport {

    @Autowired
    protected HandoverDocumentFreezer freezer;

    protected long folderF;
    protected long folderSub;
    protected long f1;
    protected long f2;
    protected long f3;

    protected void driveFixture() throws Exception {
        folderF = folder(null, "F");
        folderSub = folder(folderF, "sub");
        f1 = uploadOne(null, "f1.txt", "one");
        f2 = uploadOne(folderF, "f2.txt", "two");
        f3 = uploadOne(folderSub, "f3.txt", "three");
    }

    // --- 경로 ---

    protected static String docs(long spaceId) {
        return "/api/v1/spaces/" + spaceId + "/handover-documents";
    }

    protected static String current(long spaceId) {
        return docs(spaceId) + "/current";
    }

    protected static String readiness(long spaceId) {
        return current(spaceId) + "/readiness";
    }

    protected static String importUrl(long spaceId) {
        return current(spaceId) + "/import";
    }

    // --- 요청 ---

    protected ResultActions createBlank(String email, long spaceId) throws Exception {
        return post(docs(spaceId), email, "{\"source\":\"BLANK\"}");
    }

    /** bob이 S에 빈 문서를 만든다. */
    protected DocumentJson blankDocument() throws Exception {
        return DocumentJson.from(createBlank(BOB, s).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString());
    }

    protected String currentBody(String email, long spaceId) throws Exception {
        return get(current(spaceId), email).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
    }

    protected DocumentJson currentDocument() throws Exception {
        return DocumentJson.from(currentBody(BOB, s));
    }

    protected ResultActions save(String email, long spaceId, DocumentJson doc) throws Exception {
        return put(current(spaceId), email, doc.json());
    }

    /** bob이 S에 저장하고 정규화된 결과를 저장 요청 형태로 돌려준다. */
    protected DocumentJson saveOk(DocumentJson doc) throws Exception {
        return DocumentJson.from(save(BOB, s, doc).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString());
    }

    protected String readinessBody(long spaceId) throws Exception {
        return get(readiness(spaceId), BOB).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
    }

    /** 시작 전 확인의 누락 파일 id */
    protected List<Long> unexplained(long spaceId) throws Exception {
        List<Number> ids = JsonPath.read(readinessBody(spaceId), "$.blocking.unexplainedFiles[*].itemId");
        return ids.stream().map(Number::longValue).toList();
    }

    // --- 픽스처 ---

    /** 인계 완료로 S의 작성 중 문서를 고정한다(S5 연결점). 고정한 문서 id */
    protected long freezeCompleted(long spaceId) {
        long handoverId = completedHandoverRow(spaceId);
        return as(alice, () -> freezer.freeze(spaceId, FrozenReason.HANDOVER_COMPLETED, handoverId)).orElseThrow();
    }

    /**
     * 완료된 인계 행(bob → carol, 관리자 alice)을 DB에 바로 넣는다. 문서의 {@code handover_id}가 인계 테이블을 참조하므로(V6)
     * 인계 절차를 거치지 않는 고정 테스트가 쓴다. 인계 id
     */
    protected long completedHandoverRow(long spaceId) {
        java.sql.Timestamp now = java.sql.Timestamp.from(clock.instant());
        return jdbcTemplate.queryForObject("""
                INSERT INTO handover (space_id, group_id, assignor_id, receiver_id, status, snapshot, started_at,
                                      expires_at, assignor_signed_at, receiver_signed_at, admin_signed_at,
                                      admin_signer_id, ended_at, created_at, updated_at)
                SELECT id, group_id, ?, ?, 'COMPLETED', '{}'::jsonb, ?, ?, ?, ?, ?, ?, ?, ?, ?
                FROM space WHERE id = ?
                RETURNING id""", Long.class, bob, carol, now, now, now, now, now, alice, now, now, now, spaceId);
    }

    protected void forceReassign(long spaceId, Long to) {
        as(alice, () -> spaceService.forceReassign(alice, spaceId, new SpaceDto.ForcedReassignmentReq(to, "연락 두절")));
    }

    protected void move(long itemId, Long targetFolderId) {
        as(bob, () -> fileService.move(bob, s, itemId, new FileDto.MoveReq(targetFolderId)));
    }

    protected void purge(long itemId) {
        as(bob, () -> {
            trashService.purge(bob, s, itemId);
            return null;
        });
    }

    protected void restore(long itemId) {
        as(bob, () -> trashService.restore(bob, s, itemId));
    }

    /** bob이 담당자인 다른 스페이스 */
    protected long otherSpaceOfBob() {
        long other = createSpace(alice, g, "S3");
        assign(alice, other, bob);
        return other;
    }

    protected long attachmentRows(long documentId) {
        return count("SELECT count(*) FROM handover_document_attachment WHERE document_id = ?", documentId);
    }

    protected long exclusionRows(long documentId) {
        return count("SELECT count(*) FROM handover_document_exclusion WHERE document_id = ?", documentId);
    }

    protected long draftId(long spaceId) {
        return count("SELECT id FROM handover_document WHERE space_id = ? AND status = 'DRAFT'", spaceId);
    }

    protected static String code(String body) {
        return JsonPath.read(body, "$.code");
    }
}
