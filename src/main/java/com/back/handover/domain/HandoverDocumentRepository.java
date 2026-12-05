package com.back.handover.domain;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface HandoverDocumentRepository extends JpaRepository<HandoverDocument, Long> {

    /** 스페이스의 작성 중 문서. 쓰기는 스페이스 행을 잠근 뒤에 부른다. */
    @Query("select d from HandoverDocument d where d.spaceId = :spaceId and d.status = com.back.handover.domain.DocumentStatus.DRAFT")
    Optional<HandoverDocument> findDraft(long spaceId);

    Optional<HandoverDocument> findByIdAndSpaceId(long id, long spaceId);
}
