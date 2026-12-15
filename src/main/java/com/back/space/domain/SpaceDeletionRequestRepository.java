package com.back.space.domain;

import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface SpaceDeletionRequestRepository extends JpaRepository<SpaceDeletionRequest, Long> {

    Optional<SpaceDeletionRequest> findBySpaceIdAndStatus(long spaceId, SpaceDeletionRequest.Status status);

    /** 기한이 지난 대기 요청 (만료 작업). 기한 순 */
    @Query("""
            select r.id from SpaceDeletionRequest r
            where r.status = com.back.space.domain.SpaceDeletionRequest.Status.PENDING and r.expiresAt <= :now
            order by r.expiresAt, r.id""")
    List<Long> findOverdueIds(Instant now);

    /** 잠그기 전에 스페이스를 찾는다. 엔티티를 읽지 않으므로 낡은 상태가 남지 않는다 */
    @Query("select r.spaceId from SpaceDeletionRequest r where r.id = :id")
    Optional<Long> findSpaceId(long id);

    /** 만료 작업은 그룹 → 스페이스를 잠근 뒤 요청 행을 잠근다 */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from SpaceDeletionRequest r where r.id = :id")
    Optional<SpaceDeletionRequest> findForUpdate(long id);

    /** 담당자가 바뀌면 그 스페이스의 대기 요청이 무효가 된다 (정책 3.4 제6항). */
    @Modifying(flushAutomatically = true)
    @Query("""
            update SpaceDeletionRequest r
            set r.status = com.back.space.domain.SpaceDeletionRequest.Status.INVALIDATED, r.decidedAt = :at
            where r.spaceId = :spaceId and r.status = com.back.space.domain.SpaceDeletionRequest.Status.PENDING
            """)
    int invalidatePendingOfSpace(long spaceId, Instant at);

    /** OWNER가 바뀌거나 그룹이 삭제되면 그 그룹 모든 스페이스의 대기 요청이 무효가 된다 (정책 2.5, 3.4 제6항). */
    @Modifying(flushAutomatically = true)
    @Query(value = """
            UPDATE space_deletion_request SET status = 'INVALIDATED', decided_at = :at, updated_at = :at
            WHERE status = 'PENDING' AND space_id IN (SELECT id FROM space WHERE group_id = :groupId)
            """, nativeQuery = true)
    int invalidatePendingOfGroup(long groupId, Instant at);
}
