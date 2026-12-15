package com.back.notification.query;

import java.time.Instant;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/**
 * 알림 조회 (MyBatis, SELECT 전용). SQL은 같은 이름의 XML에 있다.
 */
@Mapper
public interface NotificationQueryMapper {

    /**
     * 받는 사람의 알림을 id 내림차순으로 {@code limit}건, {@code cursor}보다 작은 id만 읽는다.
     * 문구 재료(지금 이름과 탈퇴 여부, 인계 기한·취소 사유, 초대 이메일)와 가림 여부를 한 번의 SELECT로 함께 읽는다 (NFR-04).
     *
     * @param now 초대가 아직 대기 중인지 판정할 시각
     */
    List<Row> findPage(@Param("recipientId") long recipientId, @Param("cursor") Long cursor,
            @Param("limit") int limit, @Param("now") Instant now);

    /**
     * 알림 한 건과 문구 재료.
     *
     * @param masked 볼 수 없게 된 대상(삭제된 그룹·스페이스, 지금 멤버가 아닌 그룹)이라 일반 문구로 바꿔야 한다
     */
    record Row(long id, String type, String targetType, Long groupId, Long spaceId, Long handoverId,
            Long invitationId, boolean read, Instant createdAt, boolean masked, String groupName, String spaceName,
            String actorName, boolean actorWithdrawn, String assignorName, boolean assignorWithdrawn,
            String receiverName, boolean receiverWithdrawn, Instant expiresAt, String cancelReason,
            String invitationEmail) {
    }

    /** 안 읽은 알림 수. SQL 한 번 */
    long countUnread(@Param("recipientId") long recipientId);
}
