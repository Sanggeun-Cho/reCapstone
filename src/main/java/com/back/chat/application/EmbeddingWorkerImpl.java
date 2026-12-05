package com.back.chat.application;

import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 저장소 읽기와 임베딩 호출은 트랜잭션 밖에서 하고, 결과는 짧은 트랜잭션에서 반영한다.
 * 외부 호출 동안 DB 커넥션을 쥐지 않기 위해 클래스 수준 트랜잭션을 두지 않는다.
 */
@Service
@Transactional(propagation = Propagation.NOT_SUPPORTED)
public class EmbeddingWorkerImpl implements EmbeddingWorker {

    @Override
    public Optional<Long> claim() {
        throw new UnsupportedOperationException("S6 구현 전");
    }

    @Override
    public int drain() {
        throw new UnsupportedOperationException("S6 구현 전");
    }
}
