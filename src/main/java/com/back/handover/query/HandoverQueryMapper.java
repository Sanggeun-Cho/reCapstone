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

    /**
     * 내 서명 차례: 인계자 차례의 인계자, 인수자 차례의 인수자, 관리자 차례의 지금 OWNER가 나인 진행 중 인계 (정책 5.3 제6항·제8항).
     * {@code sort}는 {@code HandoverDto.SignatureTurnSort} 이름이다. 기한은 시작 + 14일 고정이라 DEADLINE은 인계 id 오름차순
     * ({@code cursor}보다 큰 id부터), RECENT는 내림차순({@code cursor}보다 작은 id부터)으로 {@code limit}건.
     */
    List<SignatureTurnRow> findSignatureTurns(@Param("userId") long userId, @Param("sort") String sort,
            @Param("cursor") Long cursor,
            @Param("limit") int limit, @Param("now") Instant now);

    record SignatureTurnRow(long id, Handover.Status status, long spaceId, String spaceName, long groupId,
            String groupName, long assignorId, String assignorName, boolean assignorWithdrawn, long receiverId,
            String receiverName, boolean receiverWithdrawn, Instant startedAt, Instant expiresAt) {
    }

    record SummaryRow(long id, Handover.Status status, long assignorId, String assignorName,
            boolean assignorWithdrawn, long receiverId, String receiverName, boolean receiverWithdrawn,
            Instant startedAt, Instant expiresAt, Instant endedAt, Handover.CancelReason cancelReason) {
    }
}
