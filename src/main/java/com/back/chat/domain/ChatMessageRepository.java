package com.back.chat.domain;

import java.time.Instant;
import java.util.List;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface ChatMessageRepository extends JpaRepository<ChatMessage, Long> {

    /** 맥락으로 쓸 본인의 최근 대화. 최신 순. 리셋된 기록은 엔티티 조건이 뺀다 */
    List<ChatMessage> findBySpaceIdAndUserIdOrderByIdDesc(long spaceId, long userId, Limit limit);

    /**
     * 담당자가 바뀔 때 이전 담당자의 그 스페이스 기록을 리셋한다 (정책 6.3 제2항). 리셋 시각은 90일 보관의 기준이다.
     */
    @Modifying(flushAutomatically = true, clearAutomatically = false)
    @Query(value = """
            UPDATE chat_message SET deleted_at = :now, updated_at = :now
            WHERE space_id = :spaceId AND user_id = :userId AND deleted_at IS NULL""", nativeQuery = true)
    int reset(long spaceId, long userId, Instant now);
}
