package com.back.handover.domain;

import com.back.handover.domain.Handover.Status;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

/**
 * 인계 행. "진행 중"은 서명 단계이고 {@code now < expiresAt}인 것이다 (정책 5.5).
 * 만료됐지만 정리되지 않은 행(서명 단계, {@code expiresAt <= now})은 "정리 대상"이다.
 */
public interface HandoverRepository extends JpaRepository<Handover, Long> {

    /** 서명 단계 */
    Set<Status> SIGNING = Set.of(Status.ASSIGNOR_TURN, Status.RECEIVER_TURN, Status.ADMIN_TURN);

    /** 서명·거부는 스페이스(그룹 → 스페이스)를 잠근 뒤 인계 행을 잠근다 */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select h from Handover h where h.id = :id")
    Optional<Handover> findForUpdate(long id);

    /** 잠그기 전에 스페이스를 찾는다. 엔티티를 읽지 않으므로 낡은 상태가 남지 않는다. */
    @Query("select h.spaceId from Handover h where h.id = :id")
    Optional<Long> findSpaceId(long id);

    // --- 진행 중 ---

    @Query("""
            select h.id from Handover h
            where h.spaceId = :spaceId and h.status in :signing and h.expiresAt > :now""")
    Optional<Long> findOngoingId(long spaceId, Instant now, Collection<Status> signing);

    @Query("""
            select count(h) > 0 from Handover h
            where h.groupId = :groupId and h.status in :signing and h.expiresAt > :now""")
    boolean existsOngoingInGroup(long groupId, Instant now, Collection<Status> signing);

    @Query("""
            select count(h) > 0 from Handover h
            where h.spaceId = :spaceId and h.receiverId = :userId and h.status in :signing and h.expiresAt > :now""")
    boolean existsOngoingReceiver(long spaceId, long userId, Instant now, Collection<Status> signing);

    @Query("""
            select count(h) > 0 from Handover h
            where h.groupId = :groupId and (h.assignorId = :userId or h.receiverId = :userId)
              and h.status in :signing and h.expiresAt > :now""")
    boolean existsOngoingPartyInGroup(long groupId, long userId, Instant now, Collection<Status> signing);

    /** 보관 중인(삭제된) 그룹·스페이스의 인계는 보지 않는다 (정책 7.8 제1항, 2.6 제4항) */
    @Query(value = """
            SELECT EXISTS (SELECT 1 FROM handover h
                           JOIN space s ON s.id = h.space_id AND s.deleted_at IS NULL
                           JOIN groups g ON g.id = h.group_id AND g.deleted_at IS NULL
                           WHERE (h.assignor_id = :userId OR h.receiver_id = :userId)
                             AND h.status IN ('ASSIGNOR_TURN', 'RECEIVER_TURN', 'ADMIN_TURN')
                             AND h.expires_at > :now AND h.deleted_at IS NULL)""", nativeQuery = true)
    boolean existsOngoingPartyAnywhere(long userId, Instant now);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select h from Handover h
            where h.spaceId = :spaceId and h.status in :signing and h.expiresAt > :now""")
    Optional<Handover> findOngoingForUpdate(long spaceId, Instant now, Collection<Status> signing);

    // --- 정리 대상 (만료됐지만 서명 단계) ---

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select h from Handover h
            where h.spaceId = :spaceId and h.status in :signing and h.expiresAt <= :now""")
    List<Handover> findOverdueForUpdate(long spaceId, Instant now, Collection<Status> signing);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select h from Handover h
            where h.groupId = :groupId and h.ongoingReceiverId = :userId and h.status in :signing
              and h.expiresAt <= :now""")
    List<Handover> findOverdueOfReceiverForUpdate(long groupId, long userId, Instant now,
            Collection<Status> signing);

    @Query("""
            select h.id from Handover h
            where h.status in :signing and h.expiresAt <= :now order by h.expiresAt, h.id""")
    List<Long> findOverdueIds(Instant now, Collection<Status> signing);

    @Query("select h.groupId from Handover h where h.id = :id")
    Optional<Long> findGroupId(long id);

    // --- 알림 (S7-b) ---

    /** 그룹의 진행 중인 관리자 차례 인계. OWNER가 바뀌면 새 OWNER에게 서명 차례를 알린다 (정책 5.3 제6항) */
    @Query("""
            select h from Handover h
            where h.groupId = :groupId and h.status = com.back.handover.domain.Handover.Status.ADMIN_TURN
              and h.expiresAt > :now order by h.id""")
    List<Handover> findOngoingAdminTurns(long groupId, Instant now);

    /** 만료 임박 알림 후보: 진행 중이고 기한이 {@code until} 이하이며 아직 알리지 않은 인계. 보관 중인 그룹·스페이스는 뺀다 */
    @Query(value = """
            SELECT h.id FROM handover h
            JOIN space s ON s.id = h.space_id AND s.deleted_at IS NULL
            JOIN groups g ON g.id = h.group_id AND g.deleted_at IS NULL
            WHERE h.status IN ('ASSIGNOR_TURN', 'RECEIVER_TURN', 'ADMIN_TURN') AND h.deleted_at IS NULL
              AND h.expiry_reminded_at IS NULL AND h.expires_at > :now AND h.expires_at <= :until
            ORDER BY h.expires_at, h.id""", nativeQuery = true)
    List<Long> findExpiryReminderCandidates(Instant now, Instant until);

    /** 기록에 남은 사용자의 이름과 탈퇴 여부. 탈퇴한 이용자도 읽는다 (회원 엔티티는 탈퇴자를 걸러 낸다). */
    @Query(value = """
            SELECT id AS "id", name AS "name", deleted_at IS NOT NULL AS "withdrawn", role = 'OPERATOR' AS "operator"
            FROM users WHERE id IN (:userIds)""", nativeQuery = true)
    List<Person> findPeople(Collection<Long> userIds);

    interface Person {

        Long getId();

        String getName();

        Boolean getWithdrawn();

        /** 운영자 계정인지. 이용자에게는 운영자 이름을 보이지 않는다 (정책 10.7 제8항) */
        Boolean getOperator();
    }
}
