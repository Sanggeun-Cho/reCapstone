package com.back.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.back.support.NotificationTestSupport;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 알림 메일 설정 (정책 11.3 제2항, TEST_SPEC 11.4).
 */
class NotificationSettingApiTest extends NotificationTestSupport {

    private static final String SETTINGS = "/api/v1/users/me/notification-settings";

    @Test
    @DisplayName("NTF-40: 기본은 켜짐, 끄면 false, 다시 켜면 true")
    void toggle() throws Exception {
        get("/api/v1/users/me", DAVE).andExpect(jsonPath("$.notificationMailEnabled").value(true));

        put(SETTINGS, DAVE, body("\"mailEnabled\":false")).andExpect(status().isNoContent());
        get("/api/v1/users/me", DAVE).andExpect(jsonPath("$.notificationMailEnabled").value(false));

        put(SETTINGS, DAVE, body("\"mailEnabled\":true")).andExpect(status().isNoContent());
        get("/api/v1/users/me", DAVE).andExpect(jsonPath("$.notificationMailEnabled").value(true));
    }

    @Test
    @DisplayName("NTF-41: 비로그인 401 UNAUTHENTICATED, {} / null / \"yes\"는 400 INVALID_INPUT")
    void validation() throws Exception {
        put(SETTINGS, ANON, body("\"mailEnabled\":false")).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
        for (String json : List.of("{}", body("\"mailEnabled\":null"), body("\"mailEnabled\":\"yes\""))) {
            put(SETTINGS, DAVE, json).andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
        }
    }

    @Test
    @DisplayName("NTF-42: 설정 API로 메일을 끈 dave에게 서명 차례가 오면 알림 1건, 메일 할 일 0건")
    void mailOffViaApi() throws Exception {
        put(SETTINGS, DAVE, body("\"mailEnabled\":false")).andExpect(status().isNoContent());
        readyDocument();
        long id = startOk(BOB, s, DAVE);

        signOk(BOB, id);

        assertThat(notificationRows(dave, "SIGNATURE_TURN")).isOne();
        assertThat(mailJobs(dave)).isZero();
    }
}
