package com.back.group.query;

import com.back.group.domain.GroupMemberHistory;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/**
 * 그룹 화면 조회 (MyBatis, SELECT 전용). SQL은 같은 이름의 XML에 있다.
 * 기록에 남은 탈퇴한 사용자는 이름과 탈퇴 여부를 함께 돌려준다 (정책 7.8 제3항).
 */
@Mapper
public interface GroupQueryMapper {

    /**
     * 내가 멤버인 삭제되지 않은 그룹 {@code limit}건. {@code sort}는 {@code GroupDto.MyGroupSort} 이름이다.
     * {@code cursorId}가 있으면 그 정렬에서 커서 항목(id와 이름 {@code cursorName}) 다음부터.
     */
    List<GroupRow> findMyGroups(@Param("userId") long userId, @Param("sort") String sort,
            @Param("cursorId") Long cursorId, @Param("cursorName") String cursorName, @Param("limit") int limit);

    Optional<DetailRow> findDetail(@Param("groupId") long groupId);

    List<MemberRow> findMembers(@Param("groupId") long groupId);

    List<HistoryRow> findHistory(@Param("groupId") long groupId);

    List<InvitationRow> findPendingInvitations(@Param("groupId") long groupId, @Param("now") Instant now);

    List<ReceivedInvitationRow> findReceivedInvitations(@Param("email") String email, @Param("now") Instant now);

    record GroupRow(long id, String name, boolean owner) {
    }

    record DetailRow(long id, String name, long ownerId, String ownerName, long memberCount) {
    }

    record MemberRow(long userId, String name, String email, String workPhone, boolean owner, Instant joinedAt) {
    }

    record HistoryRow(long userId, String userName, boolean userWithdrawn, GroupMemberHistory.Type type,
            long actorId, String actorName, boolean actorWithdrawn, Instant occurredAt) {
    }

    record InvitationRow(long id, String email, Instant expiresAt) {
    }

    record ReceivedInvitationRow(long id, long groupId, String groupName, String inviterName, Instant expiresAt) {
    }
}
