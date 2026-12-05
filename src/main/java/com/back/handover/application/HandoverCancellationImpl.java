package com.back.handover.application;

import org.springframework.stereotype.Component;

@Component
public class HandoverCancellationImpl implements HandoverCancellation {

    @Override
    public void cancelForForcedReassignment(long spaceId, long actorId) {
        throw new UnsupportedOperationException("S5 구현 전");
    }
}
