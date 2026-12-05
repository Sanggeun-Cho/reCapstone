package com.back.support;

import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.back.common.error.BusinessException;
import com.back.common.error.ErrorCode;
import com.back.handover.api.HandoverDto;
import com.back.handover.application.HandoverExpiryJob;
import com.back.handover.application.HandoverService;
import com.jayway.jsonpath.JsonPath;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.ResultActions;

/**
 * 인계 절차(S5) 테스트 베이스. 공통 픽스처(alice OWNER, bob이 S의 담당자, carol·dave 멤버, mallory 그룹 밖) 위에
 * 시작 전 확인을 통과하는 문서, 인계 요청 도우미, DB 확인 도우미를 둔다.
 */
public abstract class HandoverTestSupport extends HandoverDocumentTestSupport {

    /** 설정 기본값 (정책 5.5 제1항) */
    protected static final Duration EXPIRY = Duration.ofDays(14);

    @Autowired
    protected HandoverService handoverService;

    @Autowired
    protected HandoverExpiryJob expiryJob;

    // --- 경로 ---

    protected static String handovers(long spaceId) {
        return "/api/v1/spaces/" + spaceId + "/handovers";
    }

    protected static String handoverUrl(long handoverId) {
        return "/api/v1/handovers/" + handoverId;
    }

    protected static String signatures(long handoverId) {
        return handoverUrl(handoverId) + "/signatures";
    }

    protected static String rejections(long handoverId) {
        return handoverUrl(handoverId) + "/rejections";
    }

    // --- 문서 ---

    /** 사용자가 스페이스에 시작 전 확인을 통과하는 문서(기본 모듈의 모든 항목을 작성 예시로 채움)를 만든다. */
    protected DocumentJson readyDocument(String email, long spaceId) throws Exception {
        DocumentJson doc = DocumentJson.from(createBlank(email, spaceId).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString());
        for (int i = 0; i < doc.size(); i++) {
            doc.replaceData(i, ModuleExamples.full(doc.type(i)));
        }
        return DocumentJson.from(put(current(spaceId), email, doc.json()).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString());
    }

    protected DocumentJson readyDocument() throws Exception {
        return readyDocument(BOB, s);
    }

    // --- 요청 ---

    protected ResultActions start(String email, long spaceId, String receiverEmail) throws Exception {
        return post(handovers(spaceId), email, receiverEmail == null ? "{}"
                : body("\"receiverEmail\":\"" + receiverEmail + "\""));
    }

    /** 시작에 성공해야 한다. 인계 id */
    protected long startOk(String email, long spaceId, String receiverEmail) throws Exception {
        String body = start(email, spaceId, receiverEmail).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return ((Number) JsonPath.read(body, "$.id")).longValue();
    }

    /** bob이 문서를 갖추고 carol을 인수자로 S의 인계를 시작한다. */
    protected long startByBob() throws Exception {
        readyDocument();
        return startOk(BOB, s, CAROL);
    }

    /** 비밀번호로 본인 재확인을 하고 서명한다. */
    protected ResultActions sign(String email, long handoverId) throws Exception {
        return post(signatures(handoverId), email, body(REAUTH));
    }

    protected String signOk(String email, long handoverId) throws Exception {
        return sign(email, handoverId).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
    }

    protected ResultActions reject(String email, long handoverId, String reason) throws Exception {
        return post(rejections(handoverId), email, reason == null ? "{}" : body("\"reason\":\"" + reason + "\""));
    }

    protected String rejectOk(String email, long handoverId) throws Exception {
        return reject(email, handoverId, "내용 보완 필요").andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
    }

    protected String detailBody(String email, long handoverId) throws Exception {
        return get(handoverUrl(handoverId), email).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
    }

    /** bob → carol 인계를 관리자 차례(ADMIN_TURN)까지 진행한다. */
    protected long toAdminTurn() throws Exception {
        long id = startByBob();
        signOk(BOB, id);
        signOk(CAROL, id);
        return id;
    }

    /** bob → carol 인계를 완료한다. */
    protected long completeByBob() throws Exception {
        long id = toAdminTurn();
        signOk(ALICE, id);
        return id;
    }

    protected void forceReassignTo(Long to) {
        forceReassign(s, to);
    }

    /** 시계를 시작 + 기한으로 옮긴다. 이 시각부터 진행 중이 아니다. */
    protected void passExpiry() {
        clock.advance(EXPIRY);
    }

    // --- DB 확인 ---

    protected String stateOf(long handoverId) {
        return column(handoverId, "status");
    }

    protected String column(long handoverId, String column) {
        return jdbcTemplate.queryForObject("SELECT " + column + " FROM handover WHERE id = ?", String.class,
                handoverId);
    }

    protected Long longColumn(long handoverId, String column) {
        return jdbcTemplate.queryForObject("SELECT " + column + " FROM handover WHERE id = ?", Long.class,
                handoverId);
    }

    protected Instant instantColumn(long handoverId, String column) {
        Timestamp value = jdbcTemplate.queryForObject("SELECT " + column + " FROM handover WHERE id = ?",
                Timestamp.class, handoverId);
        return value == null ? null : value.toInstant();
    }

    protected long handoverRows(long spaceId) {
        return count("SELECT count(*) FROM handover WHERE space_id = ?", spaceId);
    }

    /** 서명 단계(진행 중이거나 만료됐지만 정리 전)인 행 수 */
    protected long signingRows(long spaceId) {
        return count("SELECT count(*) FROM handover WHERE space_id = ? AND status IN "
                + "('ASSIGNOR_TURN', 'RECEIVER_TURN', 'ADMIN_TURN')", spaceId);
    }

    protected Long assigneeOf(long spaceId) {
        return jdbcTemplate.queryForObject("SELECT assignee_id FROM space WHERE id = ?", Long.class, spaceId);
    }

    protected long assignmentChanges(long spaceId, String type) {
        return count("SELECT count(*) FROM assignment_change WHERE space_id = ? AND type = ?", spaceId, type);
    }

    protected static String code(ResultActions result) throws Exception {
        return JsonPath.read(result.andReturn().getResponse().getContentAsString(), "$.code");
    }

    /**
     * 테이블에 UPDATE를 거부하는 트리거를 잠시 건다. {@code when}은 트리거의 WHEN 조건이다. 장애를 넣는 대역 대신 쓴다
     * (대역 빈을 바꾸면 애플리케이션 컨텍스트를 새로 띄워야 한다).
     */
    protected void withFailingUpdate(String table, String when, ThrowingRunnable action) throws Exception {
        jdbcTemplate.execute("""
                CREATE OR REPLACE FUNCTION test_fail_update() RETURNS trigger LANGUAGE plpgsql AS $$
                BEGIN RAISE EXCEPTION 'injected failure'; END $$""");
        jdbcTemplate.execute("CREATE TRIGGER test_fail_update BEFORE UPDATE ON " + table + " FOR EACH ROW WHEN ("
                + when + ") EXECUTE FUNCTION test_fail_update()");
        try {
            action.run();
        } finally {
            jdbcTemplate.execute("DROP TRIGGER test_fail_update ON " + table);
            jdbcTemplate.execute("DROP FUNCTION test_fail_update()");
        }
    }

    @FunctionalInterface
    protected interface ThrowingRunnable {
        void run() throws Exception;
    }

    // --- 동시 실행 ---

    protected record Outcome(boolean succeeded, ErrorCode error, Object value) {
    }

    /** 두 작업을 동시에 실행한다. 업무 오류가 아닌 예외(예: FK 위반으로 인한 500)는 그대로 실패시킨다. */
    protected static List<Outcome> race(Callable<?> first, Callable<?> second) throws Exception {
        List<Outcome> outcomes = new ArrayList<>();
        try (ExecutorService executor = Executors.newFixedThreadPool(2)) {
            List<Future<Object>> futures = executor.invokeAll(List.of(first::call, second::call));
            for (Future<Object> future : futures) {
                try {
                    outcomes.add(new Outcome(true, null, future.get()));
                } catch (ExecutionException e) {
                    if (!(e.getCause() instanceof BusinessException business)) {
                        throw new AssertionError("업무 오류가 아닌 예외", e.getCause());
                    }
                    outcomes.add(new Outcome(false, business.getErrorCode(), null));
                }
            }
        }
        return outcomes;
    }

    /** 서비스로 시작한다 (동시 실행용). */
    protected HandoverDto.DetailRes startAs(long userId, long spaceId, String receiverEmail) {
        return as(userId, () -> handoverService.start(userId, spaceId, new HandoverDto.StartReq(receiverEmail)));
    }

    /** 서비스로 비밀번호 재확인 서명을 한다 (동시 실행용). */
    protected HandoverDto.DetailRes signAs(long userId, long handoverId) {
        return as(userId, () -> handoverService.sign(userId, handoverId,
                new HandoverDto.SignReq(new com.back.auth.api.AuthDto.ReauthReq(PASSWORD, null))));
    }
}
