package com.back.space;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.back.support.HandoverTestSupport;
import com.back.support.QueryCounter;
import com.jayway.jsonpath.JsonPath;
import java.sql.Timestamp;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** 스페이스 목록의 진행 중 인계 (정책 4.3, 5.5). 진행 중 인계 id를 목록 SQL에서 함께 읽는다. */
class SpaceListHandoverTest extends HandoverTestSupport {

    @Autowired
    private QueryCounter queryCounter;

    private static String groupSpaces(long groupId, int size) {
        return "/api/v1/groups/" + groupId + "/spaces?page=1&size=" + size;
    }

    /** 진행 중 인계 행(bob → carol)을 DB에 바로 넣는다. */
    private void insertOngoing(long spaceId) {
        Timestamp now = Timestamp.from(clock.instant());
        jdbcTemplate.update("""
                INSERT INTO handover (space_id, group_id, assignor_id, receiver_id, ongoing_receiver_id, status,
                                      snapshot, started_at, expires_at, created_at, updated_at)
                SELECT id, group_id, ?, ?, ?, 'ASSIGNOR_TURN', '{}'::jsonb, ?, ?, ?, ?
                FROM space WHERE id = ?""", bob, carol, carol, now, Timestamp.from(clock.instant().plus(EXPIRY)), now,
                now, spaceId);
    }

    @Test
    @DisplayName("LIST-01: S 진행 중, S2 없음, S3 만료됨(정리 전)이면 alice의 그룹 스페이스 목록에서 S만 ongoingHandoverId가 있다")
    void ongoingHandoverId() throws Exception {
        long s3 = createSpace(alice, g, "S3");
        assign(alice, s3, bob);
        readyDocument(BOB, s3);
        startOk(BOB, s3, CAROL);
        clock.advance(Duration.ofDays(1));
        long ongoing = startByBob();
        clock.advance(EXPIRY.minusDays(1));

        String body = get(groupSpaces(g, 20), ALICE).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        assertThat(JsonPath.<List<Integer>>read(body, "$.content[?(@.id == " + s + ")].ongoingHandoverId"))
                .containsExactly((int) ongoing);
        assertThat(JsonPath.<List<Object>>read(body, "$.content[?(@.id == " + s2 + ")].ongoingHandoverId"))
                .containsExactly((Object) null);
        assertThat(JsonPath.<List<Object>>read(body, "$.content[?(@.id == " + s3 + ")].ongoingHandoverId"))
                .containsExactly((Object) null);
    }

    @Test
    @DisplayName("LIST-02: 진행 중 인계가 있는 스페이스가 1개일 때와 30개일 때 목록 조회의 SQL 실행 수가 같다")
    void constantQueries() throws Exception {
        insertOngoing(s);
        get(groupSpaces(g, 50), ALICE).andExpect(status().isOk());
        queryCounter.reset();
        get(groupSpaces(g, 50), ALICE).andExpect(status().isOk());
        int small = queryCounter.count();

        for (int i = 0; i < 29; i++) {
            long space = createSpace(alice, g, "L" + i);
            assign(alice, space, bob);
            insertOngoing(space);
        }
        queryCounter.reset();
        String body = get(groupSpaces(g, 50), ALICE).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        int large = queryCounter.count();

        assertThat(JsonPath.<List<Object>>read(body, "$.content[*].ongoingHandoverId")).filteredOn(java.util.Objects::nonNull)
                .hasSize(30);
        assertThat(small).isPositive();
        assertThat(large).isEqualTo(small);
    }

    @Test
    @DisplayName("LIST-03: 진행 중이면 carol(인수자)은 S를 볼 수 있다 (정책 4.3 제1항). 내 스페이스 목록 API는 S7이라 상세 조회로 확인한다")
    void receiverSeesSpace() throws Exception {
        startByBob();

        get("/api/v1/spaces/" + s, CAROL).andExpect(status().isOk()).andExpect(jsonPath("$.id").value(s));
    }
}
