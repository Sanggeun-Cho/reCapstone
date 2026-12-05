package com.back.handover;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.back.support.DocumentJson;
import com.back.support.HandoverTestSupport;
import com.back.support.QueryCounter;
import com.jayway.jsonpath.JsonPath;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** 인계 기록 조회 (정책 5.6). 볼 수 있는 사람은 그 스페이스를 볼 수 있는 사람이다. */
class HandoverHistoryApiTest extends HandoverTestSupport {

    @Autowired
    private QueryCounter queryCounter;

    /** 거부로 취소된 인계 행을 DB에 바로 넣는다 (목록 크기 시험용). */
    private void insertRejected(long spaceId, Instant startedAt) {
        Timestamp at = Timestamp.from(startedAt);
        jdbcTemplate.update("""
                INSERT INTO handover (space_id, group_id, assignor_id, receiver_id, status, snapshot, started_at,
                                      expires_at, ended_at, cancel_reason, canceled_by, rejection_reason,
                                      created_at, updated_at)
                SELECT id, group_id, ?, ?, 'CANCELED', '{}'::jsonb, ?, ?, ?, 'REJECTED', ?, '보완', ?, ?
                FROM space WHERE id = ?""", bob, carol, at, Timestamp.from(startedAt.plus(EXPIRY)), at, bob, at, at,
                spaceId);
    }

    private static String list(long spaceId) {
        return handovers(spaceId) + "?page=1&size=20";
    }

    @Test
    @DisplayName("HIS-01: 완료 1건, 거부 1건, 만료 1건, 진행 중 1건이 있으면 alice의 목록은 200, 4건, 최신 시작 순, 요약 형식(스냅샷 없음)")
    void listAll() throws Exception {
        long rejected = startByBob();
        rejectOk(BOB, rejected);
        clock.advance(Duration.ofMinutes(1));
        long completed = startOk(BOB, s, CAROL);
        signOk(BOB, completed);
        signOk(CAROL, completed);
        signOk(ALICE, completed);
        clock.advance(Duration.ofMinutes(1));
        readyDocument(CAROL, s);
        long expired = startOk(CAROL, s, DAVE);
        passExpiry();
        long ongoing = startOk(CAROL, s, BOB);

        String body = get(list(s), ALICE).andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(4))
                .andExpect(jsonPath("$.page").value(1))
                .andExpect(jsonPath("$.size").value(20))
                .andReturn().getResponse().getContentAsString();

        assertThat(JsonPath.<List<Integer>>read(body, "$.content[*].id"))
                .containsExactly((int) ongoing, (int) expired, (int) completed, (int) rejected);
        assertThat(JsonPath.<List<String>>read(body, "$.content[*].status"))
                .containsExactly("ASSIGNOR_TURN", "CANCELED", "COMPLETED", "CANCELED");
        assertThat(JsonPath.<String>read(body, "$.content[1].cancelReason")).isEqualTo("EXPIRED");
        assertThat(JsonPath.<String>read(body, "$.content[3].cancelReason")).isEqualTo("REJECTED");
        assertThat(JsonPath.<String>read(body, "$.content[2].assignor.name")).isEqualTo("밥");
        assertThat(JsonPath.<String>read(body, "$.content[2].receiver.name")).isEqualTo("캐럴");
        assertThat(JsonPath.<Object>read(body, "$.content[2].endedAt")).isNotNull();
        assertThat(JsonPath.<List<Object>>read(body, "$.content[*].snapshot")).isEmpty();
        assertThat(JsonPath.<List<Object>>read(body, "$.content[*].startedAt")).hasSize(4);
        assertThat(JsonPath.<List<Object>>read(body, "$.content[*].expiresAt")).hasSize(4);
    }

    @Test
    @DisplayName("HIS-02 (AUTHZ 인계 기록 행): 진행 중일 때 목록·상세를 anon / mallory / dave / carol / bob / alice가 조회하면 401 / 404 / 404 / 200 / 200 / 200")
    void authorization() throws Exception {
        long id = startByBob();

        get(list(s), ANON).andExpect(status().isUnauthorized());
        get(list(s), MALLORY).andExpect(status().isNotFound());
        get(list(s), DAVE).andExpect(status().isNotFound());
        get(list(s), CAROL).andExpect(status().isOk());
        get(list(s), BOB).andExpect(status().isOk());
        get(list(s), ALICE).andExpect(status().isOk());

        get(handoverUrl(id), ANON).andExpect(status().isUnauthorized());
        get(handoverUrl(id), MALLORY).andExpect(status().isNotFound());
        get(handoverUrl(id), DAVE).andExpect(status().isNotFound());
        get(handoverUrl(id), CAROL).andExpect(status().isOk());
        get(handoverUrl(id), BOB).andExpect(status().isOk());
        get(handoverUrl(id), ALICE).andExpect(status().isOk());
    }

    @Test
    @DisplayName("HIS-03: 완료(bob → carol) 뒤 bob의 목록·상세는 404, carol은 200이고 이전 인계 기록도 전부 보인다")
    void afterCompletion() throws Exception {
        long earlier = startByBob();
        rejectOk(BOB, earlier);
        long completed = startOk(BOB, s, CAROL);
        signOk(BOB, completed);
        signOk(CAROL, completed);
        signOk(ALICE, completed);

        get(list(s), BOB).andExpect(status().isNotFound());
        get(handoverUrl(completed), BOB).andExpect(status().isNotFound());
        get(list(s), CAROL).andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(2));
        get(handoverUrl(completed), CAROL).andExpect(status().isOk());
        get(handoverUrl(earlier), CAROL).andExpect(status().isOk());
    }

    @Test
    @DisplayName("HIS-04: 인수자 dave였던 인계가 거부되면 dave는 그 상세를 볼 수 없다 (404)")
    void canceledReceiverCannotSee() throws Exception {
        readyDocument();
        long id = startOk(BOB, s, DAVE);
        rejectOk(BOB, id);

        get(handoverUrl(id), DAVE).andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("HIS-05: 없는 id / 삭제된 스페이스의 인계 id는 404")
    void notFound() throws Exception {
        long id = startByBob();
        rejectOk(BOB, id);
        post("/api/v1/spaces/" + s + "/deletion-request", ALICE, body(REAUTH)).andExpect(status().isOk());
        post("/api/v1/spaces/" + s + "/deletion-request/approve", BOB, body(REAUTH)).andExpect(status().isNoContent());

        get(handoverUrl(id + 1000), ALICE).andExpect(status().isNotFound());
        get(handoverUrl(id), ALICE).andExpect(status().isNotFound());
        get(list(s), ALICE).andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("HIS-06: 거부 뒤 bob이 문서를 고쳐도 거부된 인계 상세의 스냅샷은 시작 때 내용 그대로다")
    void snapshotIsFixedAtStart() throws Exception {
        readyDocument();
        long id = startOk(BOB, s, CAROL);
        rejectOk(BOB, id);
        String startTitle = JsonPath.read(detailBody(ALICE, id), "$.snapshot.title");

        saveOk(currentDocument().title("고친 제목").set(0, "summary", "고친 요약"));

        String body = detailBody(ALICE, id);
        assertThat(JsonPath.<String>read(body, "$.snapshot.title")).isEqualTo(startTitle).isNotEqualTo("고친 제목");
        assertThat(JsonPath.<String>read(body, "$.snapshot.modules[0].data.summary")).isNotEqualTo("고친 요약");
    }

    @Test
    @DisplayName("HIS-07: 완료 뒤 bob이 그룹을 떠나 탈퇴하면 carol이 보는 상세에서 인계자는 탈퇴한 사용자로 표시된다(withdrawn=true)")
    void withdrawnAssignor() throws Exception {
        long id = completeByBob();
        delete("/api/v1/groups/" + g + "/members/me", BOB).andExpect(status().isNoContent());
        post("/api/v1/users/me/withdrawal", BOB, body("\"password\":\"" + PASSWORD + "\"")).andExpect(status().isNoContent());

        get(handoverUrl(id), CAROL).andExpect(status().isOk())
                .andExpect(jsonPath("$.assignor.id").value(bob))
                .andExpect(jsonPath("$.assignor.withdrawn").value(true))
                .andExpect(jsonPath("$.assignor.name").value("밥"))
                .andExpect(jsonPath("$.signatures[0].signer.withdrawn").value(true))
                .andExpect(jsonPath("$.receiver.withdrawn").value(false));
    }

    @Test
    @DisplayName("HIS-08: 기록이 25건이면 page=2&size=20은 5건, totalElements=25 (페이지는 1부터 센다)")
    void paging() throws Exception {
        Instant base = clock.instant().minus(Duration.ofDays(60));
        for (int i = 0; i < 25; i++) {
            insertRejected(s, base.plus(Duration.ofHours(i)));
        }

        get(handovers(s) + "?page=2&size=20", ALICE).andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(5))
                .andExpect(jsonPath("$.totalElements").value(25))
                .andExpect(jsonPath("$.totalPages").value(2))
                .andExpect(jsonPath("$.content[0].startedAt").value(base.plus(Duration.ofHours(4)).toString()));
    }

    @Test
    @DisplayName("HIS-09: 기록이 1건일 때와 30건일 때 목록 조회의 SQL 실행 수가 같다")
    void constantQueries() throws Exception {
        Instant base = clock.instant().minus(Duration.ofDays(60));
        insertRejected(s, base);
        get(list(s), ALICE).andExpect(status().isOk());
        queryCounter.reset();
        get(list(s), ALICE).andExpect(status().isOk()).andExpect(jsonPath("$.content.length()").value(1));
        int small = queryCounter.count();

        for (int i = 1; i < 30; i++) {
            insertRejected(s, base.plus(Duration.ofHours(i)));
        }
        queryCounter.reset();
        get(handovers(s) + "?page=1&size=50", ALICE).andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(30));
        int large = queryCounter.count();

        assertThat(small).isPositive();
        assertThat(large).isEqualTo(small);
    }

    @Test
    @DisplayName("HIS-10: 진행 중일 때 carol의 상세 조회는 200이고 snapshot에 시작 때 문서 전체(모듈, 첨부 정보)가 있다. carol은 인수인계서 API로는 403")
    void receiverReadsSnapshot() throws Exception {
        long f = uploadOne(null, "f1.txt", "one");
        saveOk(readyDocument().attach(0, f));
        long id = startOk(BOB, s, CAROL);

        String body = detailBody(CAROL, id);

        assertThat(JsonPath.<List<Object>>read(body, "$.snapshot.modules")).hasSize(7);
        assertThat(JsonPath.<String>read(body, "$.snapshot.modules[0].attachments[0].name")).isEqualTo("f1.txt");
        assertThat(JsonPath.<String>read(body, "$.snapshot.modules[0].attachments[0].path")).isEqualTo("/f1.txt");
        assertThat(JsonPath.<String>read(body, "$.snapshot.modules[0].data.summary")).isNotBlank();
        get(current(s), CAROL).andExpect(status().isForbidden());
    }
}
