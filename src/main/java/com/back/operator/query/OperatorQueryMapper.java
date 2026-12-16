package com.back.operator.query;

import com.back.group.domain.GroupMemberHistory;
import com.back.handover.domain.Handover;
import com.back.operator.api.OperatorDto;
import com.back.operator.domain.OperationAction;
import com.back.operator.domain.OperationTargetType;
import com.back.space.domain.AssignmentChange;
import com.back.user.domain.UserRole;
import com.back.user.domain.UserStatus;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.jspecify.annotations.Nullable;

/**
 * 운영자 조회 화면 SQL (MyBatis, SELECT 전용, 정책 10.6). SQL은 같은 이름의 XML에 있다.
 * 기능 패키지의 조회 매퍼는 삭제되지 않은 대상과 요청자 권한을 전제로 해서 쓰지 않고, 보관 중인 그룹·스페이스까지 읽는 SQL을 따로 둔다.
 * 영구 삭제된 대상은 행이 없으므로 조회되지 않는다. 시각 기준은 호출자가 넘긴 같은 {@code now}를 쓴다.
 */
@Mapper
public interface OperatorQueryMapper {

    // --- 회원 (L1, L2) ---

    long countUsers(@Param("pattern") @Nullable String pattern, @Param("role") @Nullable UserRole role);

    List<OperatorDto.UserRow> findUsers(@Param("pattern") @Nullable String pattern,
            @Param("role") @Nullable UserRole role, @Param("offset") long offset, @Param("limit") int limit);

    /** 치워진 인증 대기 계정(탈퇴가 아님)은 없는 것으로 본다 */
    @Nullable UserDetailRow findUser(@Param("userId") long userId);

    List<OperatorDto.UserGroupRef> findUserGroups(@Param("userId") long userId);

    List<OperatorDto.AssignedSpaceRef> findAssignedSpaces(@Param("userId") long userId);

    // --- 그룹 (L3~L5) ---

    long countGroups(@Param("pattern") @Nullable String pattern, @Param("state") OperatorDto.GroupState state);

    List<GroupListRow> findGroups(@Param("pattern") @Nullable String pattern,
            @Param("state") OperatorDto.GroupState state, @Param("offset") long offset, @Param("limit") int limit);

    @Nullable GroupHeadRow findGroup(@Param("groupId") long groupId);

    List<OperatorDto.MemberRow> findGroupMembers(@Param("groupId") long groupId);

    List<GroupSpaceRow> findGroupSpaces(@Param("groupId") long groupId, @Param("now") Instant now);

    boolean existsGroup(@Param("groupId") long groupId);

    long countMemberHistory(@Param("groupId") long groupId);

    List<HistoryRow> findMemberHistory(@Param("groupId") long groupId, @Param("offset") long offset,
            @Param("limit") int limit);

    // --- 스페이스 (L6, L7) ---

    @Nullable SpaceHeadRow findSpace(@Param("spaceId") long spaceId, @Param("now") Instant now);

    boolean existsSpace(@Param("spaceId") long spaceId);

    long countAssignmentChanges(@Param("spaceId") long spaceId);

    List<AssignmentChangeRow> findAssignmentChanges(@Param("spaceId") long spaceId, @Param("offset") long offset,
            @Param("limit") int limit);

    // --- 인계 (L8~L10) ---

    long countHandovers(@Param("state") OperatorDto.HandoverState state, @Param("now") Instant now);

    List<HandoverListRow> findHandovers(@Param("state") OperatorDto.HandoverState state, @Param("now") Instant now,
            @Param("offset") long offset, @Param("limit") int limit);

    long countSpaceHandovers(@Param("spaceId") long spaceId);

    List<SpaceHandoverRow> findSpaceHandovers(@Param("spaceId") long spaceId, @Param("now") Instant now,
            @Param("offset") long offset, @Param("limit") int limit);

    /** 인계가 속한 그룹의 지금 OWNER. 그룹이 보관 중이어도 읽는다 */
    @Nullable Long findOwnerIdOfGroup(@Param("groupId") long groupId);

    // --- 지워진 대화 기록 (L11) ---

    long countChatArchives(@Param("spaceId") long spaceId, @Param("userId") @Nullable Long userId,
            @Param("cutoff") Instant cutoff);

    List<ChatArchiveRow> findChatArchives(@Param("spaceId") long spaceId, @Param("userId") @Nullable Long userId,
            @Param("cutoff") Instant cutoff, @Param("offset") long offset, @Param("limit") int limit);

    /** 지금 남아 있는 파일 이름(휴지통이어도). 영구 삭제된 파일은 행이 없다 */
    List<NameRow> findItemNames(@Param("spaceId") long spaceId, @Param("ids") Collection<Long> ids);

    /** 지금 남아 있는 인수인계서 제목(작성 중·고정 모두) */
    List<NameRow> findDocumentTitles(@Param("spaceId") long spaceId, @Param("ids") Collection<Long> ids);

    // --- 운영 기록 (L12) ---

    long countOperationLogs(@Param("filter") OperatorDto.LogFilter filter, @Param("cutoff") Instant cutoff);

    List<OperationLogRow> findOperationLogs(@Param("filter") OperatorDto.LogFilter filter,
            @Param("cutoff") Instant cutoff, @Param("offset") long offset, @Param("limit") int limit);

    // --- 행 ---

    record UserDetailRow(long id, String email, String name, @Nullable String workPhone, UserRole role,
            UserStatus status, boolean twoFactorEnabled, boolean suspended, @Nullable Instant suspendedAt,
            Instant createdAt, @Nullable Instant withdrawnAt) {
    }

    record GroupListRow(long id, String name, long ownerId, String ownerName, boolean ownerWithdrawn,
            long memberCount, long spaceCount, Instant createdAt, @Nullable Instant deletedAt) {
    }

    record GroupHeadRow(long id, String name, long ownerId, String ownerName, boolean ownerWithdrawn,
            @Nullable Long creatorId, @Nullable String creatorName, boolean creatorWithdrawn, Instant createdAt,
            @Nullable Instant deletedAt) {
    }

    record GroupSpaceRow(long id, String name, @Nullable Long assigneeId, @Nullable String assigneeName,
            boolean assigneeWithdrawn, @Nullable Instant deletedAt, @Nullable Long handoverId,
            Handover.@Nullable Status handoverStatus, @Nullable Instant handoverExpiresAt) {
    }

    record HistoryRow(long userId, String userName, boolean userWithdrawn, GroupMemberHistory.Type type,
            long actorId, String actorName, boolean actorWithdrawn, Instant occurredAt) {
    }

    record SpaceHeadRow(long id, String name, long groupId, String groupName, @Nullable Instant groupDeletedAt,
            @Nullable Long assigneeId, @Nullable String assigneeName, boolean assigneeWithdrawn, Instant createdAt,
            @Nullable Instant deletedAt, @Nullable Long handoverId, Handover.@Nullable Status handoverStatus,
            @Nullable Instant handoverExpiresAt) {
    }

    record AssignmentChangeRow(long id, AssignmentChange.Type type, @Nullable Long fromUserId,
            @Nullable String fromUserName, boolean fromUserWithdrawn, @Nullable Long toUserId,
            @Nullable String toUserName, boolean toUserWithdrawn, long actorId, String actorName,
            boolean actorWithdrawn, String reason, Instant occurredAt) {
    }

    record HandoverListRow(long id, Handover.Status status, Handover.@Nullable CancelReason cancelReason,
            long groupId, String groupName, long spaceId, String spaceName, boolean archived, long assignorId,
            String assignorName, boolean assignorWithdrawn, long receiverId, String receiverName,
            boolean receiverWithdrawn, Instant startedAt, Instant expiresAt, @Nullable Instant endedAt) {
    }

    record SpaceHandoverRow(long id, Handover.Status status, long assignorId, String assignorName,
            boolean assignorWithdrawn, long receiverId, String receiverName, boolean receiverWithdrawn,
            Instant startedAt, Instant expiresAt, @Nullable Instant endedAt,
            Handover.@Nullable CancelReason cancelReason) {
    }

    record ChatArchiveRow(long id, long userId, String userName, boolean userWithdrawn, String question,
            String answer, @Nullable String sources, Instant askedAt, Instant resetAt) {
    }

    record NameRow(long id, @Nullable String name) {
    }

    record OperationLogRow(long id, long operatorId, String operatorName, boolean operatorWithdrawn,
            OperationAction action, OperationTargetType targetType, long targetId, String reason,
            Instant occurredAt) {
    }
}
