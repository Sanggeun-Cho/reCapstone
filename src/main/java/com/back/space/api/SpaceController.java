package com.back.space.api;

import com.back.common.api.CursorToken;
import com.back.common.api.PageDto;
import com.back.common.error.ErrorCode;
import com.back.common.openapi.ApiErrors;
import com.back.common.openapi.ApiTags;
import com.back.common.security.AuthUser;
import com.back.space.application.SpaceQueryService;
import com.back.space.application.SpaceService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * 스페이스와 담당자 (정책 제3장). 삭제는 {@link SpaceDeletionController}의 양쪽 동의 절차를 거친다.
 */
@Tag(name = ApiTags.SPACE)
@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class SpaceController {

    private final SpaceService spaceService;
    private final SpaceQueryService spaceQueryService;

    @Operation(summary = "스페이스 만들기", description = "호출: OWNER만 · 정책 3.1")
    @PostMapping("/groups/{groupId}/spaces")
    @ResponseStatus(HttpStatus.CREATED)
    public SpaceDto.Res create(@AuthenticationPrincipal AuthUser user, @PathVariable long groupId,
            @Valid @RequestBody SpaceDto.NameReq req) {
        return spaceService.create(user.userId(), groupId, req);
    }

    /** 그룹의 스페이스 목록 (OWNER). 표 형태 화면이라 페이지 번호를 쓴다. */
    @Operation(summary = "그룹의 스페이스 목록",
            description = "호출: OWNER만(그룹의 모든 스페이스) · 페이지 번호 페이징 · 정렬 선택(기본 만든 순) · 정책 4.3")
    @GetMapping("/groups/{groupId}/spaces")
    public PageDto.PageRes<SpaceDto.SummaryRes> groupSpaces(@AuthenticationPrincipal AuthUser user,
            @PathVariable long groupId,
            @RequestParam(defaultValue = "OLDEST") SpaceDto.GroupSpaceSort sort,
            @RequestParam(defaultValue = "1") @Min(1) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(SpaceQueryService.MAX_PAGE_SIZE) int size) {
        return spaceQueryService.groupSpaces(user.userId(), groupId, sort, page, size);
    }

    /** 대시보드 내 스페이스. 표 형태 화면이라 페이지 번호를 쓰고, 크기는 고정이다. */
    @Operation(summary = "대시보드 내 스페이스",
            description = "호출: 로그인한 이용자(본인이 담당자이거나 진행 중 인계의 인수자인 스페이스) · 페이지 번호 페이징, 페이지당 "
                    + SpaceQueryService.DASHBOARD_PAGE_SIZE + "개 · 정렬 선택(기본 최근 만든 순) · 정책 4.3")
    @GetMapping("/users/me/dashboard/spaces")
    public PageDto.PageRes<SpaceDto.MySpaceRes> myDashboardSpaces(@AuthenticationPrincipal AuthUser user,
            @RequestParam(defaultValue = "RECENT") SpaceDto.MySpaceSort sort,
            @RequestParam(defaultValue = "1") @Min(1) int page) {
        return spaceQueryService.myDashboardSpaces(user.userId(), sort, page);
    }

    /** 프로필 내 스페이스. 대시보드와 같은 대상을 커서로 이어서 읽는다. */
    @Operation(summary = "프로필 내 스페이스",
            description = "호출: 로그인한 이용자(본인이 담당자이거나 진행 중 인계의 인수자인 스페이스) · 커서 페이징, "
                    + "정렬 선택(기본 최근 만든 순). 커서는 같은 정렬로만 이어진다 · 정책 4.3")
    @GetMapping("/users/me/spaces")
    public PageDto.TokenCursorRes<SpaceDto.MySpaceRes> mySpaces(@AuthenticationPrincipal AuthUser user,
            @RequestParam(defaultValue = "RECENT") SpaceDto.MySpaceSort sort,
            @RequestParam(required = false) String cursor,
            @RequestParam(defaultValue = "20") @Min(1) @Max(SpaceQueryService.MAX_PAGE_SIZE) int size) {
        // 형식이 틀린 커서는 DB 커넥션을 잡기 전에 400으로 끝낸다
        CursorToken after = CursorToken.decode(cursor, sort);
        return spaceQueryService.mySpaces(user.userId(), sort, after, size);
    }

    @Operation(summary = "스페이스 상세", description = "호출: OWNER, 담당자, 인수자 · 볼 수 없으면 404 · 정책 4.2, 4.3")
    @GetMapping("/spaces/{spaceId}")
    public SpaceDto.DetailRes detail(@AuthenticationPrincipal AuthUser user, @PathVariable long spaceId) {
        return spaceService.detail(user.userId(), spaceId);
    }

    @Operation(summary = "스페이스 이름 변경", description = "호출: OWNER만 · 인계 중에는 변경할 수 없다 · 정책 3.1")
    @ApiErrors({ErrorCode.HANDOVER_IN_PROGRESS})
    @PatchMapping("/spaces/{spaceId}")
    public SpaceDto.Res rename(@AuthenticationPrincipal AuthUser user, @PathVariable long spaceId,
            @Valid @RequestBody SpaceDto.NameReq req) {
        return spaceService.rename(user.userId(), spaceId, req);
    }

    /** 첫 지정·공석 충원. 담당자가 있으면 409 (바꾸려면 인계나 긴급 재지정). */
    @Operation(summary = "담당자 지정", description = "호출: OWNER만 · 담당자가 없는 스페이스에 지정한다(최초 지정, 공석 충원). 이미 담당자가 있으면 인계나 긴급 재지정을 한다 · 정책 3.2")
    @ApiErrors({ErrorCode.HANDOVER_IN_PROGRESS, ErrorCode.ASSIGNEE_ALREADY_SET, ErrorCode.NOT_GROUP_MEMBER})
    @PutMapping("/spaces/{spaceId}/assignee")
    public SpaceDto.Res assign(@AuthenticationPrincipal AuthUser user, @PathVariable long spaceId,
            @Valid @RequestBody SpaceDto.AssigneeReq req) {
        return spaceService.assign(user.userId(), spaceId, req);
    }

    @Operation(summary = "긴급 재지정", description = "호출: OWNER만 · 사유 필수. 새 담당자를 지정하지 않으면 공석이 된다 · 정책 3.3")
    @ApiErrors({ErrorCode.NOT_GROUP_MEMBER})
    @PostMapping("/spaces/{spaceId}/forced-reassignment")
    public SpaceDto.Res forceReassign(@AuthenticationPrincipal AuthUser user, @PathVariable long spaceId,
            @Valid @RequestBody SpaceDto.ForcedReassignmentReq req) {
        return spaceService.forceReassign(user.userId(), spaceId, req);
    }

    @Operation(summary = "담당자 변경 이력", description = "호출: OWNER, 현재 담당자 · 정책 3.2")
    @GetMapping("/spaces/{spaceId}/assignment-changes")
    public List<SpaceDto.AssignmentChangeRes> assignmentChanges(@AuthenticationPrincipal AuthUser user,
            @PathVariable long spaceId) {
        return spaceQueryService.assignmentChanges(user.userId(), spaceId);
    }
}
