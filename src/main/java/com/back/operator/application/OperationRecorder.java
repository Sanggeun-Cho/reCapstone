package com.back.operator.application;

import com.back.operator.domain.OperationAction;
import com.back.operator.domain.OperationLog;
import com.back.operator.domain.OperationLogRepository;
import com.back.operator.domain.OperationTarget;
import java.time.Clock;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 운영 기록을 남긴다 (정책 10.4). 업무 트랜잭션 안에서만 부를 수 있어, 업무 변경과 기록이 함께 커밋되거나 함께 롤백된다.
 * 롤백되지 않는 일(Redis 토큰 발급, 메일 발행)은 기록 뒤에 둔다. S8-b의 운영 작업도 이 클래스로 기록한다.
 */
@Component
@RequiredArgsConstructor
public class OperationRecorder {

    private final OperationLogRepository repository;
    private final Clock clock;

    /**
     * @param reason 운영자가 적은 사유(공백 아님, 500자 이하). 대상의 개인정보는 넣지 않는다 (정책 10.4 제5항)
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void record(long operatorId, OperationAction action, OperationTarget target, String reason) {
        repository.save(new OperationLog(operatorId, action, target, reason, clock.instant()));
    }
}
