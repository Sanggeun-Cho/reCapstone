package com.back.handover;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.back.common.error.ErrorCode;
import com.back.handover.application.DocumentSnapshotFactory;
import com.back.support.DocumentJson;
import com.back.support.HandoverTestSupport;
import com.back.support.ModuleExamples;
import com.jayway.jsonpath.JsonPath;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import tools.jackson.databind.json.JsonMapper;

/** 인계 시작 (정책 5.1, 5.2). */
class HandoverStartTest extends HandoverTestSupport {

    private static final int ROUNDS = 3;

    @Autowired
    private DocumentSnapshotFactory snapshotFactory;

    @Autowired
    private JsonMapper jsonMapper;

    @Test
    @DisplayName("HO-01: bob이 carol에게 시작하면 201, ASSIGNOR_TURN, currentSigner=bob, expiresAt=시작+14일. S는 즉시 읽기 전용, carol은 S를 읽고, 스냅샷은 생성기 결과와 같다")
    void start() throws Exception {
        readyDocument();
        long documentId = draftId(s);
        Instant startedAt = clock.instant();
        String expectedSnapshot = jsonMapper.writeValueAsString(as(bob, () -> snapshotFactory.create(documentId)));

        String body = start(BOB, s, CAROL)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.spaceId").value(s))
                .andExpect(jsonPath("$.status").value("ASSIGNOR_TURN"))
                .andExpect(jsonPath("$.assignor.id").value(bob))
                .andExpect(jsonPath("$.receiver.id").value(carol))
                .andExpect(jsonPath("$.currentSigner.id").value(bob))
                .andExpect(jsonPath("$.startedAt").value(startedAt.toString()))
                .andExpect(jsonPath("$.expiresAt").value(startedAt.plus(EXPIRY).toString()))
                .andExpect(jsonPath("$.endedAt").doesNotExist())
                .andExpect(jsonPath("$.signatures").isEmpty())
                .andExpect(jsonPath("$.cancellation").doesNotExist())
                .andReturn().getResponse().getContentAsString();
        long id = ((Number) JsonPath.read(body, "$.id")).longValue();

        assertThat(jsonMapper.readTree(body).get("snapshot")).isEqualTo(jsonMapper.readTree(expectedSnapshot));
        assertThat(stateOf(id)).isEqualTo("ASSIGNOR_TURN");
        assertThat(longColumn(id, "ongoing_receiver_id")).isEqualTo(carol);
        upload(BOB, s, file("a.txt", "x")).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("HANDOVER_IN_PROGRESS"));
        get("/api/v1/spaces/" + s, CAROL).andExpect(status().isOk());
    }

    @Test
    @DisplayName("HO-01a: S에 대기 중인 삭제 요청이 있으면 시작은 성공하고 삭제 요청은 무효가 된다 (정책 3.4 제6항)")
    void startInvalidatesDeletionRequest() throws Exception {
        readyDocument();
        post("/api/v1/spaces/" + s + "/deletion-request", ALICE, body(REAUTH)).andExpect(status().isOk());

        startOk(BOB, s, CAROL);

        assertThat(count("SELECT count(*) FROM space_deletion_request WHERE space_id = ? AND status = 'PENDING'", s))
                .isZero();
        assertThat(count("SELECT count(*) FROM space_deletion_request WHERE space_id = ? AND status = 'INVALIDATED'",
                s)).isEqualTo(1);
    }

    @Test
    @DisplayName("HO-02: 진행 중 인계가 있으면 다시 시작은 409 HANDOVER_IN_PROGRESS, 새 행 없음")
    void startTwice() throws Exception {
        startByBob();

        start(BOB, s, DAVE).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("HANDOVER_IN_PROGRESS"));

        assertThat(handoverRows(s)).isEqualTo(1);
    }

    @Test
    @DisplayName("HO-05: 첨부도 제외도 안 된 a.pdf가 있으면 409 HANDOVER_NOT_READY, readiness의 누락 파일에 a.pdf(경로 포함), 인계 미생성")
    void unexplainedFile() throws Exception {
        readyDocument();
        long a = uploadOne(s, null, "a.pdf", PDF);

        start(BOB, s, CAROL).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("HANDOVER_NOT_READY"))
                .andExpect(jsonPath("$.readiness.ready").value(false))
                .andExpect(jsonPath("$.readiness.blocking.unexplainedFiles[0].itemId").value(a))
                .andExpect(jsonPath("$.readiness.blocking.unexplainedFiles[0].name").value("a.pdf"))
                .andExpect(jsonPath("$.readiness.blocking.unexplainedFiles[0].path").value("/a.pdf"));

        assertThat(handoverRows(s)).isZero();
    }

    @Test
    @DisplayName("HO-05a: S의 휴지통에 항목이 1개 있으면 409 TRASH_NOT_EMPTY, 인계 미생성")
    void trashNotEmpty() throws Exception {
        readyDocument();
        long t = uploadOne(s, null, "t.txt", TEXT);
        trash(t);

        start(BOB, s, CAROL).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("TRASH_NOT_EMPTY"));

        assertThat(handoverRows(s)).isZero();
    }

    @Test
    @DisplayName("HO-05b: 필수 항목이 빈 모듈 / 아무 항목도 없는 모듈이 있으면 409 HANDOVER_NOT_READY, 응답에 해당 모듈과 항목, 인계 미생성")
    void incompleteModules() throws Exception {
        DocumentJson doc = readyDocument();
        doc.replaceData(0, DocumentJson.data("summary", "요약만 적음")).replaceData(1, ModuleExamples.empty());
        saveOk(doc);

        String body = start(BOB, s, CAROL).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("HANDOVER_NOT_READY"))
                .andReturn().getResponse().getContentAsString();

        assertThat(JsonPath.<List<String>>read(body, "$.readiness.blocking.emptyModules")).containsExactly(doc.id(1));
        assertThat(JsonPath.<List<String>>read(body,
                "$.readiness.blocking.missingRequired[?(@.moduleId == '" + doc.id(0) + "')].field"))
                .containsExactlyInAnyOrder("responsibilities", "firstWeekTodo");
        assertThat(handoverRows(s)).isZero();
    }

    @Test
    @DisplayName("HO-05c: bob이 인수인계서를 만들지 않았으면 409 HANDOVER_NOT_READY(documentMissing)")
    void documentMissing() throws Exception {
        start(BOB, s, CAROL).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("HANDOVER_NOT_READY"))
                .andExpect(jsonPath("$.readiness.blocking.documentMissing").value(true));

        assertThat(handoverRows(s)).isZero();
    }

    @Test
    @DisplayName("HO-05d: 점검 목록 경고만 있으면 시작에 성공한다")
    void warningsOnly() throws Exception {
        readyDocument();
        assertThat(JsonPath.<List<Object>>read(readinessBody(s), "$.warnings")).isNotEmpty();

        startOk(BOB, s, CAROL);
    }

    @Test
    @DisplayName("HO-05e: 휴지통에 항목이 있고 누락 파일도 있으면 409 TRASH_NOT_EMPTY (검사 순서: 휴지통 → 시작 전 확인)")
    void trashCheckedBeforeReadiness() throws Exception {
        readyDocument();
        uploadOne(s, null, "a.pdf", PDF);
        long t = uploadOne(s, null, "t.txt", TEXT);
        trash(t);

        start(BOB, s, CAROL).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("TRASH_NOT_EMPTY"));
    }

    @Test
    @DisplayName("HO-06: 첨부되지 않은 파일을 영구 삭제했으면 시작에 성공한다")
    void purgedFileIsNotMissing() throws Exception {
        readyDocument();
        long a = uploadOne(s, null, "a.pdf", PDF);
        trash(a);
        purge(a);

        startOk(BOB, s, CAROL);
    }

    @Test
    @DisplayName("HO-07: carol이 과거에 S의 담당자였어도 시작에 성공하고, 멤버십 행을 새로 만들지 않는다")
    void formerAssigneeAsReceiver() throws Exception {
        forceReassign(s, carol);
        forceReassign(s, bob);
        long memberRows = count("SELECT count(*) FROM group_member WHERE user_id = ?", carol);

        startByBob();

        assertThat(count("SELECT count(*) FROM group_member WHERE user_id = ?", carol)).isEqualTo(memberRows);
    }

    @Test
    @DisplayName("HO-09: 같은 스페이스에 동시에 두 번 시작하면 정확히 1건만 성공하고 나머지는 409 HANDOVER_IN_PROGRESS")
    void concurrentStart() throws Exception {
        for (int round = 0; round < ROUNDS; round++) {
            long space = createSpace(alice, g, "R" + round);
            assign(alice, space, bob);
            readyDocument(BOB, space);

            List<Outcome> outcomes = race(() -> startAs(bob, space, CAROL), () -> startAs(bob, space, DAVE));

            assertThat(outcomes).filteredOn(Outcome::succeeded).as("round %d", round).hasSize(1);
            assertThat(outcomes).filteredOn(outcome -> !outcome.succeeded()).extracting(Outcome::error)
                    .as("round %d", round).containsExactly(ErrorCode.HANDOVER_IN_PROGRESS);
            assertThat(handoverRows(space)).isEqualTo(1);
        }
    }

    @Test
    @DisplayName("HO-09a: 시작과 OWNER의 인수자 제거가 동시에 오면 직렬화된다. 제거가 먼저면 시작 400 NOT_GROUP_MEMBER, 시작이 먼저면 제거 409 MEMBER_HAS_RESPONSIBILITY")
    void startVersusRemoveReceiver() throws Exception {
        for (int round = 0; round < ROUNDS; round++) {
            String email = "member" + round + "@example.com";
            long member = createUser(email, "멤버" + round, null);
            join(g, alice, member);
            long space = createSpace(alice, g, "R" + round);
            assign(alice, space, bob);
            readyDocument(BOB, space);

            List<Outcome> outcomes = race(
                    () -> startAs(bob, space, email),
                    () -> as(alice, () -> {
                        groupService.removeMember(alice, g, member);
                        return null;
                    }));

            assertThat(outcomes).filteredOn(Outcome::succeeded).as("round %d", round).hasSize(1);
            assertThat(outcomes).filteredOn(outcome -> !outcome.succeeded()).extracting(Outcome::error)
                    .as("round %d", round).singleElement()
                    .isIn(ErrorCode.NOT_GROUP_MEMBER, ErrorCode.MEMBER_HAS_RESPONSIBILITY);
        }
    }

    @Test
    @DisplayName("HO-09b: 시작과 긴급 재지정이 동시에 오면 직렬화된다. 시작이 먼저면 인계가 FORCED_REASSIGNMENT로 취소, 재지정이 먼저면 bob의 시작은 404")
    void startVersusForcedReassignment() throws Exception {
        for (int round = 0; round < ROUNDS; round++) {
            long space = createSpace(alice, g, "R" + round);
            assign(alice, space, bob);
            readyDocument(BOB, space);

            List<Outcome> outcomes = race(
                    () -> startAs(bob, space, CAROL),
                    () -> as(alice, () -> spaceService.forceReassign(alice, space,
                            new com.back.space.api.SpaceDto.ForcedReassignmentReq(dave, "연락 두절"))));

            assertThat(outcomes.get(1).succeeded()).as("round %d: 재지정은 항상 성공", round).isTrue();
            if (outcomes.get(0).succeeded()) {
                assertThat(count("SELECT count(*) FROM handover WHERE space_id = ? AND status = 'CANCELED' "
                        + "AND cancel_reason = 'FORCED_REASSIGNMENT'", space)).as("round %d", round).isEqualTo(1);
            } else {
                assertThat(outcomes.get(0).error()).as("round %d", round).isEqualTo(ErrorCode.NOT_FOUND);
                assertThat(handoverRows(space)).isZero();
            }
            assertThat(assigneeOf(space)).isEqualTo(dave);
        }
    }

    @Test
    @DisplayName("HO-09c: DB에 같은 스페이스의 진행 중 행 2개를 넣으면 유니크 제약 위반")
    void oneOngoingPerSpace() {
        insertOngoing(s, carol);

        assertThatThrownBy(() -> insertOngoing(s, dave)).isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("HO-09d: 진행 중 행의 ongoing_receiver_id를 그룹 밖 사용자로 넣으면 복합 FK 위반")
    void ongoingReceiverMustBeMember() {
        assertThatThrownBy(() -> insertOngoing(s, mallory)).isInstanceOf(DataIntegrityViolationException.class);
    }

    private void insertOngoing(long spaceId, long receiverId) {
        Timestamp now = Timestamp.from(clock.instant());
        Timestamp expiresAt = Timestamp.from(clock.instant().plus(EXPIRY));
        jdbcTemplate.update("""
                INSERT INTO handover (space_id, group_id, assignor_id, receiver_id, ongoing_receiver_id, status,
                                      snapshot, started_at, expires_at, created_at, updated_at)
                SELECT id, group_id, ?, ?, ?, 'ASSIGNOR_TURN', '{}'::jsonb, ?, ?, ?, ?
                FROM space WHERE id = ?""", bob, receiverId, receiverId, now, expiresAt, now, now, spaceId);
    }
}
