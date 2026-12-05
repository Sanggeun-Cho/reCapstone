package com.back.chat;

import static org.assertj.core.api.Assertions.assertThat;

import com.back.support.ChatTestSupport;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.http.HttpMethod;

/**
 * AUTHZ-01: {@code TEST_SPEC.md} 2장 인가 매트릭스의 챗봇 행. carol 열은 인계 진행 중(인수자) 기준이다.
 */
class ChatAuthzMatrixApiTest extends ChatTestSupport {

    private static final String[] USERS = {"anon", "mallory", "dave", "carol", "bob", "alice"};

    private record Row(String feature, HttpMethod method, String path, String body, int... expected) {
    }

    private static final Row[] ROWS = {
            new Row("챗봇 질문", HttpMethod.POST, "/api/v1/spaces/{s}/chat/messages", "{\"question\":\"질문\"}",
                    401, 404, 404, 403, 201, 403),
            new Row("챗봇 기록 조회", HttpMethod.GET, "/api/v1/spaces/{s}/chat/messages", null,
                    401, 404, 404, 403, 200, 403),
            new Row("챗봇 자료 반영 상태 조회", HttpMethod.GET, "/api/v1/spaces/{s}/chat/knowledge", null,
                    401, 404, 404, 403, 200, 403),
    };

    static Stream<Arguments> cells() {
        return Stream.of(ROWS).flatMap(row -> Stream.of(0, 1, 2, 3, 4, 5)
                .map(i -> Arguments.of(row.feature(), USERS[i], row, row.expected()[i])));
    }

    @ParameterizedTest(name = "{0} / {1} → {3}")
    @MethodSource("cells")
    @DisplayName("AUTHZ-01: 챗봇 인가 매트릭스")
    void matrix(String feature, String user, Row row, int expected) throws Exception {
        handoverStatus.start(s, g, bob, carol);

        int actual = call(row.method(), row.path().replace("{s}", String.valueOf(s)), ChatApiTest.email(user),
                row.body()).andReturn().getResponse().getStatus();

        assertThat(actual).as(feature + " / " + user).isEqualTo(expected);
    }
}
