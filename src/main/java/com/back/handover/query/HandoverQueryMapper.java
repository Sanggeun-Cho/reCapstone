package com.back.handover.query;

import com.back.handover.domain.Handover;
import java.time.Instant;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/**
 * 인계 기록 화면 조회 (MyBatis, SELECT 전용). SQL은 같은 이름의 XML에 있다.
 * 기한이 지났지만 정리되지 않은 인계는 취소(기한 만료, 종료 시각 = 기한)로 읽는다.
 */
@Mapper
public interface HandoverQueryMapper {

    long countBySpace(@Param("spaceId") long spaceId);

    /** 스페이스의 인계 기록 한 페이지. 최신 시작 순. 당사자 이름과 탈퇴 여부를 함께 읽는다 (정책 7.8 제3항). */
    List<SummaryRow> findBySpace(@Param("spaceId") long spaceId, @Param("offset") long offset,
            @Param("limit") int limit, @Param("now") Instant now);

    record SummaryRow(long id, Handover.Status status, long assignorId, String assignorName,
            boolean assignorWithdrawn, long receiverId, String receiverName, boolean receiverWithdrawn,
            Instant startedAt, Instant expiresAt, Instant endedAt, Handover.CancelReason cancelReason) {
    }
}
