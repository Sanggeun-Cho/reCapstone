package com.back.operator.application;

import com.back.operator.domain.OperationAction;
import com.back.operator.domain.OperationTarget;
import org.springframework.stereotype.Component;

/**
 * 운영 기록을 남긴다 (정책 10.4). 업무 트랜잭션 안에서만 부를 수 있어, 업무 변경과 기록이 함께 커밋되거나 함께 롤백된다.
 */
@Component
public class OperationRecorder {

    public void record(long operatorId, OperationAction action, OperationTarget target, String reason) {
        throw new UnsupportedOperationException("S8-a 구현 전");
    }
}
