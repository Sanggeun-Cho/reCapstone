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
}
