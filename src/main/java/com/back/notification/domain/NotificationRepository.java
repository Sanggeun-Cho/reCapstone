package com.back.notification.domain;

import java.time.Instant;
import java.util.Collection;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

/**
 * 알림 행. 목록과 안 읽은 수는 {@code NotificationQueryMapper}가 읽는다. 지울 때 메일 할 일은 FK(ON DELETE CASCADE)로 함께 지워진다.
 */
public interface NotificationRepository extends JpaRepository<Notification, Long> {

    /** 받는 사람 본인의 알림. 남의 것은 없는 것과 같다 (정책 4.3 제5항) */
    Optional<Notification> findByIdAndRecipientId(long id, long recipientId);

    @Modifying(flushAutomatically = true)
    @Query("update Notification n set n.readAt = :now where n.recipientId = :recipientId and n.readAt is null")
    int markAllRead(long recipientId, Instant now);

    /** 탈퇴한 사람이 받은 알림 (정책 7.8). 그 사람이 행위자인 다른 사람의 알림은 남긴다 */
    @Modifying(flushAutomatically = true)
    @Query(value = "DELETE FROM notification WHERE recipient_id = :recipientId", nativeQuery = true)
    int deleteByRecipient(long recipientId);

    /** 보관 기간이 끝난 알림 (정책 11.2 제3항). 읽음 여부와 관계없다 */
    @Modifying(flushAutomatically = true)
    @Query(value = "DELETE FROM notification WHERE created_at <= :cutoff", nativeQuery = true)
    int deleteCreatedAtOrBefore(Instant cutoff);

    /** 영구 삭제되는 그룹의 알림. 초대·그룹 알림은 그룹 id를 가진다 (V9 제약) */
    @Modifying(flushAutomatically = true)
    @Query(value = "DELETE FROM notification WHERE group_id IN (:groupIds)", nativeQuery = true)
    int deleteForGroups(Collection<Long> groupIds);

    /** 영구 삭제되는 스페이스의 알림. 인계 알림은 스페이스 id를 가진다 (V9 제약) */
    @Modifying(flushAutomatically = true)
    @Query(value = "DELETE FROM notification WHERE space_id IN (:spaceIds)", nativeQuery = true)
    int deleteForSpaces(Collection<Long> spaceIds);
}
