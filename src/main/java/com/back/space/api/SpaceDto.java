package com.back.space.api;

import com.back.auth.api.AuthDto;
import com.back.common.api.CursorToken;
import com.back.group.api.GroupDto;
import com.back.handover.domain.Handover;
import com.back.space.domain.AssignmentChange;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Instant;

public final class SpaceDto {

    public static final int REASON_MAX = 500;

    private SpaceDto() {
    }

    public record NameReq(
            @NotBlank @Pattern(regexp = GroupDto.NAME_PATTERN, message = GroupDto.NAME_MESSAGE) String name) {
    }

    public record Res(long id, String name, GroupDto.UserRef assignee) {
    }

    public record DetailRes(long id, String name, GroupDto.Res group, GroupDto.UserRef assignee) {
    }

    /** OWNER가 보는 그룹의 스페이스 목록 한 줄. */
    public record SummaryRes(long id, String name, GroupDto.UserRef assignee, Long ongoingHandoverId,
            boolean deletionPending) {
    }

    /** 다른 응답 안에서 가리키는 스페이스. */
    public record Ref(long id, String name) {
    }

    /** 내 스페이스(대시보드·프로필) 정렬 (DESIGN_REVIEW 6.16) */
    @Schema(description = "RECENT: 최근 만든 순(기본) · NAME: 이름 순(영문 대소문자 무시, 같으면 만든 순) · "
            + "DEADLINE: 진행 중 인계의 기한이 가까운 순(같으면 최근 만든 순), 인계가 없는 스페이스는 뒤에 최근 만든 순")
    public enum MySpaceSort implements CursorToken.Sort {
        RECENT(CursorToken.Key.ID), NAME(CursorToken.Key.NAME), DEADLINE(CursorToken.Key.EXP);

        private final CursorToken.Key cursorKey;

        MySpaceSort(CursorToken.Key cursorKey) {
            this.cursorKey = cursorKey;
        }

        @Override
        public CursorToken.Key cursorKey() {
            return cursorKey;
        }
    }

    /** 그룹의 스페이스 목록(OWNER) 정렬 (DESIGN_REVIEW 6.16). 페이지 번호 목록이라 커서가 없다 */
    @Schema(description = "OLDEST: 만든 순(기본) · RECENT: 최근 만든 순 · NAME: 이름 순(영문 대소문자 무시, 같으면 만든 순)")
    public enum GroupSpaceSort {
        OLDEST, RECENT, NAME
    }

    /** 내 스페이스에서 나의 역할. 인수자는 본인을 지정할 수 없어 둘이 겹치지 않는다 (정책 5.1 제2항). */
    public enum MyRole {
        ASSIGNEE, RECEIVER
    }

    /** 진행 중인 인계(서명 단계이고 기한 전). */
    public record OngoingHandoverRes(long id, Handover.Status status, Instant expiresAt) {
    }

    /**
     * 내 스페이스 한 줄: 본인이 담당자이거나 진행 중 인계의 인수자인 스페이스 (정책 4.3 제1항·제6항).
     * 담당자가 없는 스페이스는 이 목록에 나오지 않는다.
     */
    public record MySpaceRes(long id, String name, GroupDto.Res group, GroupDto.UserRef assignee, MyRole myRole,
            @Schema(description = "진행 중인 인계가 있을 때만") OngoingHandoverRes ongoingHandover) {
    }

    /** 첫 지정·공석 충원. */
    public record AssigneeReq(@NotNull Long userId) {
    }

    /** 긴급 재지정. {@code userId}가 없으면 담당자를 비운다 (정책 3.3 제2항). */
    public record ForcedReassignmentReq(Long userId, @NotBlank @Size(max = REASON_MAX) String reason) {
    }

    public record AssignmentChangeRes(long id, AssignmentChange.Type type, GroupDto.RecordedUserRef from,
            GroupDto.RecordedUserRef to, GroupDto.RecordedUserRef actor, String reason, Instant occurredAt) {
    }

    // --- 삭제 요청 (정책 3.4) ---

    public record DeletionReq(AuthDto.ReauthReq reauth) {
    }

    public record RejectReq(@Size(max = REASON_MAX) String reason) {
    }

    public record DeletionRequestRes(GroupDto.UserRef requestedBy, Instant requestedAt, Instant expiresAt) {
    }

    /** 삭제 요청 결과. 동의할 상대가 없으면 바로 삭제되고({@code deleted: true}), 아니면 대기 요청을 돌려준다. */
    public record DeletionResultRes(boolean deleted, DeletionRequestRes request) {
    }
}
