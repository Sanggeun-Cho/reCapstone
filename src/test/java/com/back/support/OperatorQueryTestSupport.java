package com.back.support;

import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.back.auth.api.AuthDto;
import com.back.group.api.GroupDto;
import com.back.space.api.SpaceDto;
import com.back.space.application.SpaceDeletionService;
import com.back.user.application.UserService;
import com.jayway.jsonpath.JsonPath;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.ResultActions;

/**
 * 운영 조회 테스트 베이스 (TEST_SPEC 10장 운영 조회, OPS-70~99). 보관 중인 그룹·스페이스는 기존 삭제 경로로 만든다.
 */
public abstract class OperatorQueryTestSupport extends OperatorTestSupport {

    protected static final String OP = "/api/v1/operator";
    protected static final Duration RETENTION = Duration.ofDays(30);
    protected static final AuthDto.ReauthReq PASSWORD_REAUTH = new AuthDto.ReauthReq(PASSWORD, null);

    @Autowired
    protected SpaceDeletionService spaceDeletionService;

    @Autowired
    protected UserService userService;

    // --- 요청 ---

    /** op1 확인 세션으로 운영 조회 API를 부른다. {@code path}는 {@code /api/v1/operator} 뒤의 경로 */
    protected ResultActions opGet(String path) throws Exception {
        return get(OP + path, OP1);
    }

    /** op1 확인 세션으로 부르고 200 응답 본문을 돌려준다. */
    protected String opBody(String path) throws Exception {
        return opGet(path).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
    }

    // --- 상태 만들기 ---

    /** "G 보관": alice가 G를 삭제한다. */
    protected void archiveG() {
        deleteGroup(alice, g, "G");
    }

    protected void deleteGroup(long ownerId, long groupId, String name) {
        as(ownerId, () -> {
            groupService.delete(ownerId, groupId, new GroupDto.DeleteReq(name, PASSWORD_REAUTH));
            return null;
        });
    }

    /** OWNER가 혼자 삭제할 수 있는 스페이스(담당자 없음 또는 OWNER 겸임)를 따로 삭제한다. */
    protected void deleteSpaceAlone(long ownerId, long spaceId) {
        as(ownerId, () -> spaceDeletionService.request(ownerId, spaceId, new SpaceDto.DeletionReq(PASSWORD_REAUTH)));
    }

    /** OWNER가 요청하고 담당자가 동의해 스페이스를 따로 삭제한다. */
    protected void deleteSpaceTogether(long ownerId, long assigneeId, long spaceId) {
        as(ownerId, () -> spaceDeletionService.request(ownerId, spaceId, new SpaceDto.DeletionReq(PASSWORD_REAUTH)));
        as(assigneeId, () -> {
            spaceDeletionService.approve(assigneeId, spaceId, new SpaceDto.DeletionReq(PASSWORD_REAUTH));
            return null;
        });
    }

    protected void withdraw(long userId) {
        as(userId, () -> {
            userService.withdraw(userId, PASSWORD, null);
            return null;
        });
    }

    /** 영구 삭제 작업 */
    protected void runPurge() {
        purgeService.purgeExpired();
    }

    /** 이력 정렬이 시각 동률에 기대지 않게 시계를 1초 넘긴다. */
    protected void tick() {
        clock.advance(Duration.ofSeconds(1));
    }

    // --- 응답 ---

    protected static <T> T at(String body, String path) {
        return JsonPath.read(body, path);
    }

    protected static long longAt(String body, String path) {
        return ((Number) JsonPath.read(body, path)).longValue();
    }

    protected static List<Long> ids(String body, String path) {
        List<Number> values = JsonPath.read(body, path);
        return values.stream().map(Number::longValue).toList();
    }

    protected static List<Map<String, Object>> rows(String body, String path) {
        return JsonPath.read(body, path);
    }
}
