package com.back.notification.application;

import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 메일 서버 호출은 트랜잭션 밖에서 하고, 결과는 짧은 트랜잭션에서 반영한다.
 * 외부 호출 동안 DB 커넥션을 쥐지 않기 위해 클래스 수준 트랜잭션을 두지 않는다 (선례 EmbeddingWorkerImpl).
 */
@Service
@Transactional(propagation = Propagation.NOT_SUPPORTED)
public class NotificationMailWorkerImpl implements NotificationMailWorker {

    @Override
    public Optional<Long> claim() {
        throw new UnsupportedOperationException("S7-b 구현 전");
    }

    @Override
    public int drain() {
        throw new UnsupportedOperationException("S7-b 구현 전");
    }
}
