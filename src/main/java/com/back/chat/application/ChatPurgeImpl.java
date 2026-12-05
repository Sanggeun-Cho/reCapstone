package com.back.chat.application;

import java.time.Instant;
import java.util.List;
import org.springframework.stereotype.Component;

@Component
public class ChatPurgeImpl implements ChatPurge {

    @Override
    public void deleteSpaces(List<Long> spaceIds) {
        throw new UnsupportedOperationException("S6 구현 전");
    }

    @Override
    public int deleteExpiredHistory(Instant now) {
        throw new UnsupportedOperationException("S6 구현 전");
    }
}
