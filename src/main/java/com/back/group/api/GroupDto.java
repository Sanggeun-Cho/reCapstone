package com.back.group.api;

import com.back.auth.api.AuthDto;
import com.back.common.api.CursorToken;
import com.back.group.domain.Group;
import com.back.group.domain.GroupMemberHistory;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import java.time.Instant;

public final class GroupDto {

    /**
     * 앞뒤 공백을 뺀 길이가 1~50자이고 제어 문자(U+0000~U+001F, U+007F)가 없는 이름 (정책 2.1 제1항, 3.1). 서비스는
     * {@code strip()}으로 유니코드 공백(전각 공백 등)까지 지우므로 패턴도 {@code (?U)}로 유니코드 공백을 공백으로 본다. 그래야 검증을
     * 통과한 이름이 공백을 지운 뒤 비거나 길이 판정이 어긋나지 않는다. 앞뒤의 탭·줄바꿈은 공백이라 지우고 받는다.
     * 제어 문자를 막는 것은 이름 순 커서({@code CursorToken})와 규칙을 맞추기 위해서다 (DESIGN_REVIEW 6.16).
     */
    public static final String NAME_PATTERN =
            "(?U)\\s*[^\\s\\x00-\\x1F\\x7F](?:[^\\x00-\\x1F\\x7F]{0,48}[^\\s\\x00-\\x1F\\x7F])?\\s*";
    public static final String NAME_MESSAGE = "앞뒤 공백을 뺀 1~50자이고 줄바꿈·탭 같은 제어 문자가 없어야 합니다.";

    /** 증빙 보관 기간이 끝나 이름을 지운 탈퇴자의 이름 자리에 남기는 값 (정책 7.9, 영구 삭제 작업). */
    public static final String WITHDRAWN_USER_NAME = "탈퇴한 사용자";

    private GroupDto() {
    }

    public record NameReq(@NotBlank @Pattern(regexp = NAME_PATTERN, message = NAME_MESSAGE) String name) {
    }

    public record Res(long id, String name) {

        public static Res from(Group group) {
            return new Res(group.getId(), group.getName());
        }
    }

    /** 내 그룹 정렬 (DESIGN_REVIEW 6.16) */
    @Schema(description = "RECENT: 최근 만든 순(기본) · NAME: 이름 순(영문 대소문자 무시, 같으면 만든 순)")
    public enum MyGroupSort implements CursorToken.Sort {
        RECENT(CursorToken.Key.ID), NAME(CursorToken.Key.NAME);

        private final CursorToken.Key cursorKey;

        MyGroupSort(CursorToken.Key cursorKey) {
            this.cursorKey = cursorKey;
        }

        @Override
        public CursorToken.Key cursorKey() {
            return cursorKey;
        }
    }

    /** 내 그룹 목록의 한 줄. {@code owner}는 내가 OWNER인지. */
    public record SummaryRes(long id, String name, boolean owner) {
    }

    public record UserRef(long id, String name) {
    }

    public record DetailRes(long id, String name, UserRef owner, long memberCount) {
    }

    public record MemberRes(long userId, String name, String email, String workPhone, boolean owner,
            Instant joinedAt) {
    }

    /**
     * 기록에 남은 사용자. 탈퇴했으면 이름과 함께 {@code withdrawn=true}를 주고, "(탈퇴)" 표기는 프론트가 붙인다 (정책 7.8 제3항).
     */
    public record RecordedUserRef(long id, String name, boolean withdrawn) {
    }

    public record HistoryRes(RecordedUserRef user, GroupMemberHistory.Type type, RecordedUserRef actor,
            Instant occurredAt) {
    }

    /** 그룹 삭제. 그룹 이름을 그대로 입력하고 본인 재확인을 거친다 (정책 2.5 제3항). */
    public record DeleteReq(@NotNull String confirmName, AuthDto.ReauthReq reauth) {
    }

    public record TransferReq(@NotNull Long userId, AuthDto.ReauthReq reauth) {
    }
}
