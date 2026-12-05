package com.back.handover.domain;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

/**
 * 첨부 행은 저장할 때 모두 지우고 다시 쓴다. 다시 쓸 때 영속성 컨텍스트에 같은 키의 엔티티가 남지 않도록,
 * 쓰기 흐름에서는 엔티티 대신 {@link Link}로 읽는다.
 */
public interface HandoverDocumentAttachmentRepository
        extends JpaRepository<HandoverDocumentAttachment, HandoverDocumentAttachment.Key> {

    /** 모듈별 첨부 순서대로 */
    @Query("""
            select a.moduleId as moduleId, a.itemId as itemId, a.position as position
            from HandoverDocumentAttachment a
            where a.documentId = :documentId
            order by a.moduleId, a.position
            """)
    List<Link> findLinks(long documentId);

    @Modifying(flushAutomatically = true)
    @Query("delete from HandoverDocumentAttachment a where a.documentId = :documentId")
    int deleteByDocument(long documentId);

    interface Link {

        UUID getModuleId();

        Long getItemId();

        int getPosition();
    }
}
