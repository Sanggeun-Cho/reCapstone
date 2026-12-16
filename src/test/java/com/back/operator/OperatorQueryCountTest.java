package com.back.operator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.back.support.DocumentJson;
import com.back.support.OperatorQueryTestSupport;
import com.back.support.QueryCounter;
import com.jayway.jsonpath.JsonPath;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * 운영 조회의 SQL 수 (TEST_SPEC 10장 운영 조회 OPS-99a, NFR-04). 대상이 2건일 때와 12건일 때 SQL 실행 수가 같아야 한다.
 */
class OperatorQueryCountTest extends OperatorQueryTestSupport {

    private static final int SMALL = 2;
    private static final int LARGE = 12;

    @Autowired
    QueryCounter queryCounter;

    private int sequence;

    @FunctionalInterface
    private interface Seeder {
        void add(int count) throws Exception;
    }

    @BeforeEach
    void warmOperatorSession() throws Exception {
        session(OP1);
        sequence = 0;
    }

    private void repeat(int count, Step step) throws Exception {
        for (int i = 0; i < count; i++) {
            step.run(sequence++);
        }
    }

    @FunctionalInterface
    private interface Step {
        void run(int index) throws Exception;
    }

    private record Measure(int queries, int items) {
    }

    private Measure measure(String path, String itemsPath) throws Exception {
        queryCounter.reset();
        String body = opBody(path);
        int queries = queryCounter.count();
        List<?> items = JsonPath.read(body, itemsPath);
        return new Measure(queries, items.size());
    }

    private void assertConstantQueries(String path, String itemsPath, Seeder seeder) throws Exception {
        seeder.add(SMALL);
        opBody(path);
        Measure small = measure(path, itemsPath);

        seeder.add(LARGE - SMALL);
        Measure large = measure(path, itemsPath);

        assertThat(large.items() - small.items()).as("%s: 응답 건수가 추가한 만큼 늘었다", path)
                .isGreaterThanOrEqualTo(LARGE - SMALL);
        assertThat(small.queries()).as("%s: 카운터가 SQL을 센다", path).isPositive();
        assertThat(large.queries())
                .as("%s: %d건일 때 SQL %d회, %d건일 때 SQL %d회", path, SMALL, small.queries(), LARGE, large.queries())
                .isEqualTo(small.queries());
    }

    @Test
    @DisplayName("OPS-99a L1: 회원 목록")
    void users() throws Exception {
        // 근거: 정책 10.6, NFR-04
        // when / then: 대상 2건일 때와 12건일 때 SQL 수가 같다
        assertConstantQueries("/users?size=100", "$.content",
                count -> repeat(count, i -> createUser("u" + i + "@example.com", "회원" + i, null)));
    }

    @Test
    @DisplayName("OPS-99a L2: 회원 상세 (소속 그룹·맡은 스페이스, 보관 중 섞음)")
    void userDetail() throws Exception {
        // 근거: 정책 10.6, NFR-04
        // when / then: 대상 2건일 때와 12건일 때 SQL 수가 같다
        assertConstantQueries("/users/" + bob, "$.groups", count -> repeat(count, i -> {
            long group = createGroup(alice, "B" + i);
            join(group, alice, bob);
            long space = createSpace(alice, group, "BS" + i);
            assign(alice, space, bob);
            if (i % 2 == 1) {
                deleteGroup(alice, group, "B" + i);
            }
        }));
        assertConstantQueries("/users/" + carol, "$.assignedSpaces", count -> repeat(count, i -> {
            long space = createSpace(alice, g, "CS" + i);
            assign(alice, space, carol);
        }));
    }

    @Test
    @DisplayName("OPS-99a L3: 그룹 목록 (보관 중 섞음)")
    void groups() throws Exception {
        // 근거: 정책 10.6, NFR-04
        // when / then: 대상 2건일 때와 12건일 때 SQL 수가 같다
        assertConstantQueries("/groups?size=100", "$.content", count -> repeat(count, i -> {
            long group = createGroup(i % 2 == 0 ? alice : bob, "그룹" + i);
            if (i % 3 == 0) {
                deleteGroup(i % 2 == 0 ? alice : bob, group, "그룹" + i);
            }
        }));
    }

    @Test
    @DisplayName("OPS-99a L4: 그룹 상세 (멤버·스페이스)")
    void groupDetail() throws Exception {
        // 근거: 정책 10.6, NFR-04
        // when / then: 대상 2건일 때와 12건일 때 SQL 수가 같다
        assertConstantQueries("/groups/" + g, "$.members", count -> repeat(count, i -> {
            long member = createUser("m" + i + "@example.com", "멤버" + i, null);
            join(g, alice, member);
            long space = createSpace(alice, g, "MS" + i);
            assign(alice, space, member);
        }));
    }

    @Test
    @DisplayName("OPS-99a L5: 그룹 멤버 이력")
    void memberHistory() throws Exception {
        // 근거: 정책 10.6, NFR-04
        // when / then: 대상 2건일 때와 12건일 때 SQL 수가 같다
        assertConstantQueries("/groups/" + g + "/member-history?size=100", "$.content",
                count -> repeat(count, i -> join(g, alice, createUser("h" + i + "@example.com", "이력" + i, null))));
    }

    @Test
    @DisplayName("OPS-99a L7: 담당자 변경 이력")
    void assignmentChanges() throws Exception {
        // 근거: 정책 10.6, NFR-04
        // when / then: 대상 2건일 때와 12건일 때 SQL 수가 같다
        assertConstantQueries("/spaces/" + s + "/assignment-changes?size=100", "$.content",
                count -> repeat(count, i -> forceReassign(s, i % 2 == 0 ? carol : dave)));
    }

    /** 완료된 인계 행을 당사자와 관리자를 정해 SQL로 넣는다. */
    private void insertCompletedHandover(long spaceId, long assignor, long receiver, long admin) {
        java.sql.Timestamp now = java.sql.Timestamp.from(clock.instant());
        jdbcTemplate.update("""
                INSERT INTO handover (space_id, group_id, assignor_id, receiver_id, status, snapshot, started_at,
                                      expires_at, assignor_signed_at, receiver_signed_at, admin_signed_at,
                                      admin_signer_id, ended_at, created_at, updated_at)
                SELECT id, group_id, ?, ?, 'COMPLETED', '{}'::jsonb, ?, ?, ?, ?, ?, ?, ?, ?, ?
                FROM space WHERE id = ?""", assignor, receiver, now, now, now, now, now, admin, now, now, now,
                spaceId);
    }

    private long newUser(String prefix, int i) {
        return createUser(prefix + i + "@example.com", prefix + i, null);
    }

    @Test
    @DisplayName("OPS-99a L8: 인계 목록 (그룹·스페이스·당사자가 모두 다름)")
    void handovers() throws Exception {
        // 근거: 정책 10.6, NFR-04
        // when / then: 대상 2건일 때와 12건일 때 SQL 수가 같다
        assertConstantQueries("/handovers?state=ALL&size=100", "$.content", count -> repeat(count, i -> {
            long owner = newUser("ho", i);
            long group = createGroup(owner, "HG" + i);
            long space = createSpace(owner, group, "HS" + i);
            insertCompletedHandover(space, newUser("ha", i), newUser("hr", i), owner);
        }));
    }

    @Test
    @DisplayName("OPS-99a L9: 스페이스의 인계 기록 (당사자가 모두 다름)")
    void spaceHandovers() throws Exception {
        // 근거: 정책 10.6, NFR-04
        // when / then: 대상 2건일 때와 12건일 때 SQL 수가 같다
        assertConstantQueries("/spaces/" + s2 + "/handovers?size=100", "$.content", count -> repeat(count, i ->
                insertCompletedHandover(s2, newUser("sa", i), newUser("sr", i), alice)));
    }

    @Test
    @DisplayName("OPS-99a L11: 지워진 대화 기록 (메시지마다 다른 사람·다른 파일 출처·다른 문서 출처)")
    void chatArchives() throws Exception {
        // 근거: 정책 10.6, NFR-04
        // when / then: 대상 2건일 때와 12건일 때 SQL 수가 같다
        assertConstantQueries("/spaces/" + s + "/chat-archives?size=100", "$.content", count -> repeat(count, i -> {
            // 인수인계서를 만들어 고정해 두면 메시지마다 다른 문서(제목·모듈)를 가리킬 수 있다
            DocumentJson doc = blankDocument();
            long document = draftId(s);
            freezeCompleted(s);
            long file = uploadOne(null, "c" + i + ".txt", "내용" + i);
            long message = insertMessage(s, newUser("cu", i), "질문" + i, "답변" + i, clock.instant(),
                    clock.instant());
            jdbcTemplate.update("UPDATE chat_message SET sources = ?::jsonb WHERE id = ?",
                    "[{\"type\":\"FILE\",\"itemId\":" + file + "},{\"type\":\"DOCUMENT\",\"documentId\":" + document
                            + ",\"moduleId\":\"" + doc.id(0) + "\"}]", message);
        }));
    }

    @Test
    @DisplayName("OPS-99a L12: 운영 기록")
    void operationLogs() throws Exception {
        // 근거: 정책 10.6, NFR-04
        // when / then: 대상 2건일 때와 12건일 때 SQL 수가 같다
        assertConstantQueries("/operation-logs?size=100", "$.content", count -> repeat(count, i ->
                insertOperationLog(createOperator("lo" + i + "@example.com", "운영자" + i), "USER", alice,
                        clock.instant().minus(Duration.ofMinutes(i)))));
    }
}
