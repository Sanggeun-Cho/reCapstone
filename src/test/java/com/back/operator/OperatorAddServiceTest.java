package com.back.operator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import com.back.common.error.BusinessException;
import com.back.operator.api.OperatorDto;
import com.back.operator.application.OperatorService;
import com.back.support.OperatorTestSupport;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * 운영자 추가 서비스 (TEST_SPEC OPS-51~53). 보안 필터를 거치지 않고 서비스를 직접 부른다.
 */
class OperatorAddServiceTest extends OperatorTestSupport {

    @Autowired
    OperatorService operatorService;

    @Test
    @DisplayName("OPS-51: 운영 기록을 남기지 못하면 계정·메일·설정 토큰이 모두 남지 않는다")
    void rollsBackWhenLogFails() {
        OperatorDto.AddReq req = request(nextCode(op1Secret));

        withFailingInsert("operation_log", () -> {
            Throwable thrown = catchThrowable(() -> as(op1, () -> operatorService.add(op1, req)));
            assertThat(thrown).as("주입한 INSERT 실패가 일어나야 한다").rootCause().hasMessageContaining("injected failure");
        });

        assertThat(userIdByEmail(NEW_OP)).isNull();
        assertThat(greenMail.getReceivedMessages()).isEmpty();
        assertThat(redis.keys("auth:ott:*")).isEmpty();
    }

    @Test
    @DisplayName("OPS-52: 이용자 id로 서비스를 직접 부르면 OperatorGuard가 DB 역할로 ACCESS_DENIED를 낸다")
    void userDeniedByGuard() {
        Throwable thrown = catchThrowable(() -> as(bob, () -> operatorService.add(bob, request("000000"))));

        assertThat(thrown).isInstanceOf(BusinessException.class);
        assertThat(errorCode(thrown)).isEqualTo("ACCESS_DENIED");
        assertThat(userIdByEmail(NEW_OP)).isNull();
    }

    @Test
    @DisplayName("OPS-53: 2단계 인증이 꺼진 운영자 id로 직접 부르면 OPERATOR_TWO_FACTOR_REQUIRED다")
    void operatorWithoutTwoFactorDenied() {
        Throwable thrown = catchThrowable(() -> as(op0, () -> operatorService.add(op0, request("000000"))));

        assertThat(errorCode(thrown)).isEqualTo("OPERATOR_TWO_FACTOR_REQUIRED");
        assertThat(userIdByEmail(NEW_OP)).isNull();
    }

    private static OperatorDto.AddReq request(String code) {
        return new OperatorDto.AddReq(NEW_OP, "새 운영자", "야간 담당 추가", new OperatorDto.ReauthCode(code));
    }
}
