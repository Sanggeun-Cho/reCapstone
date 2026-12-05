package com.back.handover.application;

import com.back.handover.domain.DocumentSnapshot;
import org.springframework.stereotype.Component;

/** 작성 중 문서의 스냅샷을 만든다. S5 인계 시작과 고정이 같은 형식을 쓴다. */
@Component
public class DocumentSnapshotFactory {

    public DocumentSnapshot create(long documentId) {
        throw new UnsupportedOperationException("S4 구현 전");
    }
}
