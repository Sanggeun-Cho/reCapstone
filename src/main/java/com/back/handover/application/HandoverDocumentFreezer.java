package com.back.handover.application;

import com.back.handover.domain.FrozenReason;
import java.util.Optional;

/** 담당자가 바뀔 때 작성 중 문서를 고정한다 (정책 9.5). 부르는 쪽의 트랜잭션 안에서 돈다. */
public interface HandoverDocumentFreezer {

    /** 고정한 문서 id. 작성 중 문서가 없으면 비어 있다. */
    Optional<Long> freeze(long spaceId, FrozenReason reason, Long handoverId);
}
