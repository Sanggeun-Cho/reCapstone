package com.back.handover.query;

import com.back.file.domain.DriveItem;
import com.back.handover.domain.DocumentStatus;
import com.back.handover.domain.FrozenReason;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/**
 * 인수인계서 화면 조회 (MyBatis, SELECT 전용). SQL은 같은 이름의 XML에 있다.
 * 경로는 최상위부터의 경로이고, 항목이나 조상 중 하나라도 휴지통에 있으면 {@code trashed}다.
 */
@Mapper
public interface HandoverDocumentQueryMapper {

    Optional<DocumentRow> findDraft(@Param("spaceId") long spaceId);

    /** 스페이스의 문서 하나. 다른 스페이스의 id는 찾지 못한다 */
    Optional<DocumentRow> findDocument(@Param("spaceId") long spaceId, @Param("documentId") long documentId);

    /** 고정 문서. 고정 최신순 */
    List<FrozenRow> findFrozen(@Param("spaceId") long spaceId);

    /** 첨부. 모듈별 첨부 순서대로 */
    List<AttachmentRow> findAttachments(@Param("documentId") long documentId);

    /** 제외 표시. 파일 id 순서 */
    List<ExclusionRow> findExclusions(@Param("documentId") long documentId);

    /**
     * 누락 파일: 휴지통에 있지 않은 파일 중 첨부(직접 또는 첨부한 폴더 아래)도 제외 표시도 없는 파일 (정책 9.3 제6항).
     * {@code documentId}가 null이면 모든 파일이다. 경로순
     */
    List<UnexplainedRow> findUnexplainedFiles(@Param("spaceId") long spaceId, @Param("documentId") Long documentId);

    record DocumentRow(long id, String title, long version, int schemaVersion, DocumentStatus status,
            Instant updatedAt, String content, String snapshot, Instant frozenAt, FrozenReason frozenReason,
            String authorName, boolean authorWithdrawn) {
    }

    record FrozenRow(long id, String title, String authorName, boolean authorWithdrawn, Instant frozenAt,
            FrozenReason frozenReason) {
    }

    /** {@code moduleId}는 UUID 문자열이다 */
    record AttachmentRow(String moduleId, long itemId, DriveItem.Type kind, String name, String path,
            boolean trashed) {
    }

    record ExclusionRow(long itemId, String name, String path, boolean trashed, String reason,
            String markedByName, boolean markedByWithdrawn, Instant markedAt) {
    }

    record UnexplainedRow(long itemId, String name, String path) {
    }
}
