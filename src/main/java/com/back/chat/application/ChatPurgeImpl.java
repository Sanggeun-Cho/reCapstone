package com.back.chat.application;

import jakarta.persistence.EntityManager;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Component
@RequiredArgsConstructor
public class ChatPurgeImpl implements ChatPurge {

    /** 리셋된 대화 기록의 보관 기간 (정책 6.3 제3항, 7.9) */
    static final Duration RESET_HISTORY_RETENTION = Duration.ofDays(90);

    private final EntityManager em;

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void deleteSpaces(List<Long> spaceIds) {
        if (spaceIds.isEmpty()) {
            return;
        }
        for (String table : List.of("knowledge_chunk", "embedding_job", "chat_message")) {
            em.createNativeQuery("DELETE FROM " + table + " WHERE space_id IN (:ids)")
                    .setParameter("ids", spaceIds)
                    .executeUpdate();
        }
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public int deleteExpiredHistory(Instant now) {
        return em.createNativeQuery("DELETE FROM chat_message WHERE deleted_at <= :cutoff")
                .setParameter("cutoff", now.minus(RESET_HISTORY_RETENTION))
                .executeUpdate();
    }
}
