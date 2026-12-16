package com.back.operator.api;

import com.back.chat.api.ChatDto;
import com.back.group.api.GroupDto.RecordedUserRef;
import com.back.handover.domain.Handover;
import com.back.operator.domain.OperationAction;
import com.back.operator.domain.OperationTargetType;
import com.back.user.domain.User;
import com.back.user.domain.UserRole;
import com.back.user.domain.UserStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import org.jspecify.annotations.Nullable;

public final class OperatorDto {

    /** 운영 기록 사유의 최대 길이 (operation_log.reason) */
    public static final int REASON_MAX = 500;

    private OperatorDto() {
    }

    /**
     * 운영자의 본인 재확인 값. 운영자는 2단계 인증이 켜져 있으므로 일회용 코드(또는 복구 코드)만 받는다 (정책 10.2 제5항).
     */
    public record ReauthCode(String code) {
    }

    /**
     * @param reauth 없으면 서비스가 {@code REAUTH_FAILED}로 거부한다(실패 횟수에는 넣지 않는다)
     */
    public record AddReq(
            @Schema(description = "추가할 운영자의 이메일. 앞뒤 공백을 지우고 소문자로 바꿔 저장한다") @NotBlank @Email @Size(max = 254)
            String email,
            @Schema(description = "이름. 앞뒤 공백을 지운다") @NotBlank @Size(max = 50) String name,
            @Schema(description = "운영 기록에 남길 사유. 대상의 개인정보를 적지 않는다 (정책 10.4 제5항)") @NotBlank @Size(max = REASON_MAX)
            String reason,
            @Schema(description = "본인 재확인. 인증 앱 코드나 복구 코드 (정책 10.2 제5항)") @Valid ReauthCode reauth) {

        public AddReq {
            email = email == null ? null : User.normalizeEmail(email);
            name = name == null ? null : name.strip();
        }
    }

    /**
     * 운영 변경 작업의 공통 요청 (정책 10.7 제1항). {@code reauth}가 없으면 서비스가 {@code REAUTH_FAILED}로 거부한다.
     */
    public record ActionReq(
            @Schema(description = "운영 기록에 남길 사유. 이용자에게는 보이지 않는다 (정책 10.7 제8항)") @NotBlank @Size(max = REASON_MAX)
            String reason,
            @Schema(description = "본인 재확인. 인증 앱 코드나 복구 코드 (정책 10.2 제5항)") @Valid ReauthCode reauth) {
    }

    /**
     * 운영자의 담당자 변경 요청 (정책 10.7 제5항).
     *
     * @param userId 새 담당자. null이면 담당자를 비운다
     */
    public record AssigneeReq(
            @Schema(description = "새 담당자 id. null이면 비운다") Long userId,
            @Schema(description = "운영 기록에 남길 사유. 이용자에게는 보이지 않는다 (정책 10.7 제8항)") @NotBlank @Size(max = REASON_MAX)
            String reason,
            @Schema(description = "본인 재확인. 인증 앱 코드나 복구 코드 (정책 10.2 제5항)") @Valid ReauthCode reauth) {
    }

    /** 비밀번호를 정하기 전이라 {@code status}는 {@code PENDING}이다. */
    public record AddRes(long id, String email, String name, UserRole role, UserStatus status) {

        public static AddRes from(User user) {
            return new AddRes(user.getId(), user.getEmail(), user.getName(), user.getRole(), user.getStatus());
        }
    }

    // --- 운영 조회 (정책 10.6) ---

    /** 그룹 목록의 상태 조건 */
    public enum GroupState {
        ACTIVE, ARCHIVED, ALL
    }

    /** 인계 목록의 상태 조건. {@code ONGOING}은 기한 전 서명 단계이고 그룹·스페이스가 삭제되지 않은 인계 */
    public enum HandoverState {
        ONGOING, ALL
    }

    /** 회원 목록 한 줄 */
    public record UserRow(long id, String email, String name, UserRole role, UserStatus status,
            boolean twoFactorEnabled, @Schema(description = "정지된 계정인지 (정책 10.8)") boolean suspended,
            Instant createdAt) {
    }

    /** 회원이 속한 그룹. {@code archived}는 그룹이 보관 중인지 */
    public record UserGroupRef(long id, String name, boolean owner, boolean archived) {
    }

    /** 회원이 맡은 스페이스. {@code archived}는 스페이스가 따로 삭제되었거나 그룹이 보관 중인지 */
    public record AssignedSpaceRef(long id, String name, long groupId, boolean archived) {
    }

    /** 회원 상세. 비밀번호, 2단계 인증 비밀키, 복구 코드, 로그인 실패 횟수는 넣지 않는다 */
    public record UserDetailRes(long id, String email, String name, @Nullable String workPhone, UserRole role,
            UserStatus status, boolean twoFactorEnabled,
            @Schema(description = "정지된 계정인지 (정책 10.8)") boolean suspended,
            @Schema(description = "정지한 시각. 정지되지 않았으면 없음") @Nullable Instant suspendedAt, Instant createdAt,
            @Schema(description = "탈퇴한 시각. 탈퇴하지 않았으면 없음") @Nullable Instant withdrawnAt,
            List<UserGroupRef> groups, List<AssignedSpaceRef> assignedSpaces) {
    }

    /** 그룹 목록 한 줄. {@code spaceCount}는 따로 삭제한 스페이스를 뺀다 */
    public record GroupRow(long id, String name, RecordedUserRef owner, long memberCount, long spaceCount,
            Instant createdAt, @Nullable Instant deletedAt) {
    }

    /** 그룹 상세의 멤버 */
    public record MemberRow(long userId, String name, String email, @Nullable String workPhone, boolean owner,
            boolean withdrawn, Instant joinedAt) {
    }

    /** 진행 중인 인계 (기한 전 서명 단계) */
    public record OngoingHandoverRef(long id, Handover.Status status, Instant expiresAt) {
    }

    /** 그룹 상세의 스페이스. {@code deletedAt}은 그룹보다 먼저 따로 삭제한 경우만 */
    public record GroupSpaceRow(long id, String name, @Nullable RecordedUserRef assignee, @Nullable Instant deletedAt,
            @Nullable OngoingHandoverRef ongoingHandover) {
    }

    /** 그룹 상세. 보관 중이 아니면 {@code deletedAt}·{@code restoreDeadline}은 없다 */
    public record GroupDetailRes(long id, String name, RecordedUserRef owner,
            @Schema(description = "그룹을 만든 사람. 기록이 없으면 없음") @Nullable RecordedUserRef creator,
            Instant createdAt, @Nullable Instant deletedAt,
            @Schema(description = "복구할 수 있는 마지막 시각(삭제 시각 + 보관 기간). 지났어도 영구 삭제 전이면 보인다")
            @Nullable Instant restoreDeadline,
            @Schema(description = "보관 중에 OWNER가 탈퇴해 복구할 수 없음 (정책 2.6 제5항)") boolean ownerWithdrawn,
            List<MemberRow> members, List<GroupSpaceRow> spaces) {
    }

    /** 스페이스 상세의 그룹 */
    public record SpaceGroupRef(long id, String name, @Nullable Instant deletedAt) {
    }

    /** 스페이스 상세. {@code deletedAt}·{@code restoreDeadline}은 스페이스 자신을 따로 삭제한 경우만 */
    public record SpaceDetailRes(long id, String name, SpaceGroupRef group, @Nullable RecordedUserRef assignee,
            Instant createdAt, @Nullable Instant deletedAt, @Nullable Instant restoreDeadline,
            @Nullable OngoingHandoverRef ongoingHandover) {
    }

    public record NamedRef(long id, String name) {
    }

    /** 인계 목록 한 줄. 기한이 지난 서명 단계는 취소(기한 만료)로 보인다 */
    public record HandoverRow(long id, Handover.Status status, Handover.@Nullable CancelReason cancelReason,
            NamedRef group, NamedRef space,
            @Schema(description = "그룹이나 스페이스가 보관 중") boolean archived,
            RecordedUserRef assignor, RecordedUserRef receiver, Instant startedAt, Instant expiresAt,
            @Nullable Instant endedAt) {
    }

    /** 지워진 대화 기록의 출처. 파일은 이름(영구 삭제면 없음), 문서는 제목과 모듈 id */
    public record ArchivedSourceRes(ChatDto.SourceType type, @Nullable Long itemId, @Nullable String name,
            @Nullable Long documentId, @Nullable String title, @Nullable String moduleId) {
    }

    /** 지워진 대화 기록 한 줄 */
    public record ChatArchiveRes(long id, RecordedUserRef user, String question, String answer,
            @Schema(description = "읽을 수 없는 과거 기록은 없음") @Nullable List<ArchivedSourceRes> sources,
            Instant askedAt, @Schema(description = "화면에서 지워진 시각") Instant resetAt) {
    }

    /** 운영 기록 조건. 모두 선택이고 기간은 양 끝을 포함한다 */
    public record LogFilter(@Nullable Long operatorId, @Nullable OperationAction action,
            @Nullable OperationTargetType targetType, @Nullable Long targetId, @Nullable Instant from,
            @Nullable Instant to) {
    }

    public record OperationLogRes(long id, RecordedUserRef operator, OperationAction action,
            OperationTargetType targetType, long targetId, String reason, Instant occurredAt) {
    }
}
