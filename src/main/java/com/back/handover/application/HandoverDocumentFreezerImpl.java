package com.back.handover.application;

import com.back.handover.domain.FrozenReason;
import java.util.Optional;
import org.springframework.stereotype.Component;

@Component
public class HandoverDocumentFreezerImpl implements HandoverDocumentFreezer {

    @Override
    public Optional<Long> freeze(long spaceId, FrozenReason reason, Long handoverId) {
        throw new UnsupportedOperationException("S4 구현 전");
    }
}
