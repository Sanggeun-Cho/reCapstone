package com.back.chat.query;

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
     *
     * @param embedding 질문 벡터의 pgvector 리터럴. 예: {@code [0.1,0.2,...]}
     */
    List<ChunkHit> search(@Param("spaceId") long spaceId, @Param("embedding") String embedding,
            @Param("limit") int limit);

    /** 검색된 청크 하나와 출처를 만들 메타데이터 */
    record ChunkHit(long chunkId, String sourceType, Long itemId, Long documentId, String moduleId, Integer page,
            String content, double distance) {
    }
}
