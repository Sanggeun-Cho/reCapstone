package com.back.common.error;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class ErrorMessageTest {

    @Test
    @DisplayName("OAS-09: 모든 오류 코드의 기본 사용자 문구는 비어 있지 않고, 오류 코드 상수 이름을 담지 않는다 (정책 용어 OWNER는 허용)")
    void userMessages() {
        List<String> codeNames = Arrays.stream(ErrorCode.values()).map(Enum::name).toList();

        for (ErrorCode code : ErrorCode.values()) {
            assertThat(code.getMessage()).as(code.name()).isNotBlank();
            assertThat(codeNames).as("%s의 문구에 오류 코드 이름이 들어 있다: %s", code.name(), code.getMessage())
                    .noneMatch(code.getMessage()::contains);
        }
    }

    @Test
    @DisplayName("프레임워크가 만든 응답에 붙일 코드는 공통 코드에서만 고른다. 같은 상태의 도메인 코드(503 STORAGE_UNAVAILABLE 등)는 고르지 않는다")
    void fromStatusPicksOnlyCommonCodes() {
        assertThat(ErrorCode.fromStatus(400)).isEqualTo(ErrorCode.INVALID_INPUT);
        assertThat(ErrorCode.fromStatus(403)).isEqualTo(ErrorCode.ACCESS_DENIED);
        assertThat(ErrorCode.fromStatus(405)).isEqualTo(ErrorCode.METHOD_NOT_ALLOWED);
        assertThat(ErrorCode.fromStatus(409)).isEqualTo(ErrorCode.CONFLICT);
        assertThat(ErrorCode.fromStatus(503)).isEqualTo(ErrorCode.INTERNAL_ERROR);
        assertThat(ErrorCode.fromStatus(423)).isEqualTo(ErrorCode.INVALID_INPUT);
        assertThat(ErrorCode.fromStatus(413)).isEqualTo(ErrorCode.INVALID_INPUT);
    }
}
