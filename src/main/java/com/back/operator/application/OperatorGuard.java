package com.back.operator.application;

import com.back.common.error.BusinessException;
import com.back.common.error.ErrorCode;
import com.back.user.domain.User;
import com.back.user.domain.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 운영자 기능의 서비스 계층 판정. 보안 필터는 세션의 권한으로 거르고, 여기서는 DB의 역할·활성·2단계 인증 상태로 다시 확인한다.
 * 운영자 API 서비스는 모든 작업의 처음에 부른다(S8-b 포함).
 */
@Component
@RequiredArgsConstructor
public class OperatorGuard {

    private final UserRepository userRepository;

    /**
     * 활성 운영자가 아니거나 정지된 운영자이면 {@code ACCESS_DENIED}, 2단계 인증이 꺼져 있으면 {@code OPERATOR_TWO_FACTOR_REQUIRED}.
     * 정지된 운영자는 세션이 끊기지만, 정지 직전에 시작한 요청도 여기서 막는다 (정책 10.8 제7항).
     */
    public User check(long operatorId) {
        User operator = userRepository.findById(operatorId)
                .filter(user -> user.isOperator() && user.isActive() && !user.isSuspended())
                .orElseThrow(() -> new BusinessException(ErrorCode.ACCESS_DENIED));
        if (!operator.isTwoFactorEnabled()) {
            throw new BusinessException(ErrorCode.OPERATOR_TWO_FACTOR_REQUIRED);
        }
        return operator;
    }
}
