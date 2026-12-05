package com.back.handover;

import static org.assertj.core.api.Assertions.assertThat;

import com.back.support.HandoverDocumentTestSupport;
import java.util.stream.Stream;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.api.DisplayName;
import org.springframework.http.HttpMethod;

/**
 * AUTHZ-01: {@code TEST_SPEC.md} 2장 인가 매트릭스 중 인수인계서 네 행. carol 열은 인계 진행 중(인수자) 기준이고, 나머지 열은 평상시다.
 * 행위마다 필요한 문서 상태(없음, 작성 중, 고정)를 먼저 만든다.
 */
class HandoverDocumentAuthzMatrixApiTest extends HandoverDocumentTestSupport {

    private static final String[] USERS = {"anon", "mallory", "dave", "carol", "bob", "alice"};

    /** NONE: 문서 없음, DRAFT: 작성 중 문서, FROZEN: 고정 문서 하나(작성 중 없음) */
    private enum Setup {
        NONE, DRAFT, FROZEN
    }

    private record Row(String feature, Setup setup, HttpMethod method, String path, String body, int... expected) {
    }

    private static final Row[] ROWS = {
            new Row("모듈 정보 조회", Setup.NONE, HttpMethod.GET, "/api/v1/handover-documents/module-types", null,
                    401, 200, 200, 200, 200, 200),
            new Row("목록 조회", Setup.DRAFT, HttpMethod.GET, "/api/v1/spaces/{s}/handover-documents", null,
                    401, 404, 404, 403, 200, 200),
            new Row("작성 중 조회", Setup.DRAFT, HttpMethod.GET, "/api/v1/spaces/{s}/handover-documents/current", null,
                    401, 404, 404, 403, 200, 200),
            new Row("시작 전 확인", Setup.DRAFT, HttpMethod.GET,
                    "/api/v1/spaces/{s}/handover-documents/current/readiness", null,
                    401, 404, 404, 403, 200, 200),
            new Row("생성", Setup.NONE, HttpMethod.POST, "/api/v1/spaces/{s}/handover-documents",
                    "{\"source\":\"BLANK\"}",
                    401, 404, 404, 403, 201, 403),
            new Row("저장", Setup.DRAFT, HttpMethod.PUT, "/api/v1/spaces/{s}/handover-documents/current", "{draft}",
                    401, 404, 404, 403, 200, 403),
            new Row("불러오기", Setup.FROZEN, HttpMethod.POST, "/api/v1/spaces/{s}/handover-documents/current/import",
                    "{\"version\":0,\"source\":\"IMPORT\",\"sourceDocumentId\":{frozen}}",
                    401, 404, 404, 403, 200, 403),
            new Row("초기화", Setup.DRAFT, HttpMethod.POST, "/api/v1/spaces/{s}/handover-documents/current/import",
                    "{\"version\":0,\"source\":\"BLANK\"}",
                    401, 404, 404, 403, 200, 403),
            new Row("고정 문서 조회", Setup.FROZEN, HttpMethod.GET, "/api/v1/spaces/{s}/handover-documents/{frozen}", null,
                    401, 404, 404, 404, 200, 200),
    };

    static Stream<Arguments> cells() {
        return Stream.of(ROWS).flatMap(row -> Stream.of(0, 1, 2, 3, 4, 5)
                .map(i -> Arguments.of(row.feature(), USERS[i], row, row.expected()[i])));
    }

    @ParameterizedTest(name = "{0} / {1} → {3}")
    @MethodSource("cells")
    @DisplayName("AUTHZ-01: 인수인계서 인가 매트릭스")
    void matrix(String feature, String user, Row row, int expected) throws Exception {
        String draft = "";
        String frozen = "0";
        if (row.setup() == Setup.FROZEN) {
            createBlank(BOB, s);
            frozen = String.valueOf(freezeCompleted(s));
            if (feature.equals("불러오기")) {
                createBlank(BOB, s);
            }
        } else if (row.setup() == Setup.DRAFT) {
            draft = blankDocument().json();
        }
        if (user.equals("carol")) {
            handoverStatus.start(s, g, bob, carol);
        }
        String path = row.path().replace("{s}", String.valueOf(s)).replace("{frozen}", frozen);
        String body = row.body() == null ? null : row.body().replace("{draft}", draft).replace("{frozen}", frozen);

        int actual = call(row.method(), path, email(user), body).andReturn().getResponse().getStatus();

        assertThat(actual).as(feature + " / " + user).isEqualTo(expected);
    }

    private static String email(String user) {
        return switch (user) {
            case "anon" -> ANON;
            case "mallory" -> MALLORY;
            case "dave" -> DAVE;
            case "carol" -> CAROL;
            case "bob" -> BOB;
            default -> ALICE;
        };
    }
}
