package com.back.chat.application;

import com.back.chat.domain.ChatMessageRepository;
import java.time.Instant;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 담당자 변경의 트랜잭션 안에서 이전 담당자의 기록을 리셋한다. 리셋이 실패하면 담당자 변경도 롤백된다 (RST-02).
 */
@Component
@RequiredArgsConstructor
public class ChatHistoryResetterImpl implements ChatHistoryResetter {

    private final ChatMessageRepository messageRepository;

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void reset(long spaceId, long previousAssigneeId, Instant now) {
        messageRepository.reset(spaceId, previousAssigneeId, now);
    }
}
