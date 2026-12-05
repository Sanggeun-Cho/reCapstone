package com.back.handover.domain;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

/**
 * 제외 행은 저장할 때 모두 지우고 다시 쓴다. 다시 쓸 때 영속성 컨텍스트에 같은 키의 엔티티가 남지 않도록,
 * 쓰기 흐름에서는 엔티티 대신 {@link Marked}로 읽는다.
 */
public interface HandoverDocumentExclusionRepository
        extends JpaRepository<HandoverDocumentExclusion, HandoverDocumentExclusion.Key> {

    /** 파일 id 순서 */
    @Query("""
            select e.itemId as itemId, e.reason as reason, e.markedBy as markedBy, e.markedAt as markedAt
            from HandoverDocumentExclusion e
            where e.documentId = :documentId
            order by e.itemId
            """)
    List<Marked> findMarked(long documentId);

    @Modifying(flushAutomatically = true)
    @Query("delete from HandoverDocumentExclusion e where e.documentId = :documentId")
    int deleteByDocument(long documentId);

    /** 표시한 사람의 이름. 탈퇴한 이용자도 읽는다 (회원 엔티티는 탈퇴자를 걸러 낸다). */
    @Query(value = "SELECT id AS \"id\", name AS \"name\" FROM users WHERE id IN (:userIds)", nativeQuery = true)
    List<UserName> findUserNames(Collection<Long> userIds);

    interface Marked {

        Long getItemId();

        String getReason();

        Long getMarkedBy();

        Instant getMarkedAt();
    }

    interface UserName {

        Long getId();

        String getName();
    }
}
