package com.back.chat.query;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/**
 * 챗봇 조회 (MyBatis, SELECT 전용). SQL은 같은 이름의 XML에 있다.
 */
@Mapper
public interface ChatQueryMapper {

    /**
     * 질문과 가장 가까운 청크 {@code limit}개를 코사인 거리 순으로 찾는다. 유사도 하한은 두지 않는다 (DESIGN_REVIEW.md 6.13).
     * 그 스페이스의 청크만, 삭제되지 않은 스페이스에서, 휴지통 밖 파일과 작성 중 문서·가장 최근 고정 문서만 본다 (정책 6.1 제2항, 9.6).
     * 범위를 먼저 거른 뒤 거리를 정확히 계산한다(근사 인덱스가 필터에 걸려 k개보다 적게 돌려주는 일을 막는다).
     *
     * @param embedding 질문 벡터의 pgvector 리터럴. 예: {@code [0.1,0.2,...]}
     */
    List<ChunkHit> search(@Param("spaceId") long spaceId, @Param("embedding") String embedding,
            @Param("limit") int limit);

    /** 검색된 청크 하나와 출처를 만들 메타데이터 */
    record ChunkHit(long chunkId, String sourceType, Long itemId, Long documentId, String moduleId, Integer page,
            String content, double distance) {
    }

    /** 본인의 살아 있는(리셋되지 않은) 대화 기록. 최신 순으로 {@code limit}건, {@code cursor}보다 작은 id만 */
    List<MessageRow> findMessages(@Param("spaceId") long spaceId, @Param("userId") long userId,
            @Param("cursor") Long cursor, @Param("limit") int limit);

    record MessageRow(long id, String question, String answer, String sources, Instant createdAt) {
    }

    /** 휴지통 밖 파일의 이름과 경로. 휴지통에 있거나 없는 파일은 결과에 없다 */
    List<FileRow> findLiveFiles(@Param("spaceId") long spaceId, @Param("itemIds") Collection<Long> itemIds);

    record FileRow(long id, String name, String path) {
    }

    /** 참고 범위의 문서(작성 중 문서, 가장 최근 고정 문서)와 작성자. 범위 밖 문서는 결과에 없다 */
    List<DocumentRow> findScopedDocuments(@Param("spaceId") long spaceId,
            @Param("documentIds") Collection<Long> documentIds);

    record DocumentRow(long id, String status, Instant frozenAt, String content, long authorId, String authorName,
            boolean authorWithdrawn) {
    }

    /** 휴지통 밖 파일의 반영 상태별 개수. 할 일이 없거나 처리 중이면 대기로 센다 */
    List<StatusCount> countFileStatuses(@Param("spaceId") long spaceId);

    record StatusCount(String status, long count) {
    }

    /** 반영에 실패했거나 지원하지 않는 휴지통 밖 파일. 경로 순 */
    List<ProblemRow> findProblemFiles(@Param("spaceId") long spaceId);

    record ProblemRow(long itemId, String name, String path, String status, String errorCode) {
    }

    /** 참고 범위 문서의 반영 상태 */
    List<DocumentStatusRow> findDocumentStatuses(@Param("spaceId") long spaceId);

    record DocumentStatusRow(long documentId, String state, String status) {
    }
}
