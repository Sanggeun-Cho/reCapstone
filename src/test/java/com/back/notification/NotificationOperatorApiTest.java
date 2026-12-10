package com.back.notification;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.back.support.OperatorTestSupport;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

/**
 * 운영자 계정의 알림 기능 (TEST_SPEC NTF-27, 정책 10.2 제3항·11.1 제4항).
 * 운영자 픽스처(op1 확인 세션)가 필요해 {@link OperatorTestSupport}를 쓴다.
 */
class NotificationOperatorApiTest extends OperatorTestSupport {

    @Test
    @DisplayName("NTF-27: 2단계 인증을 마친 운영자 세션으로 알림 네 경로와 알림 메일 설정을 부르면 403 OPERATOR_NOT_ALLOWED")
    void operatorCannotUseNotifications() throws Exception {
        for (MockHttpServletRequestBuilder request : List.of(
                MockMvcRequestBuilders.get("/api/v1/notifications"),
                MockMvcRequestBuilders.get("/api/v1/notifications/unread-count"),
                MockMvcRequestBuilders.post("/api/v1/notifications/1/read"),
                MockMvcRequestBuilders.post("/api/v1/notifications/read-all"),
                MockMvcRequestBuilders.put("/api/v1/users/me/notification-settings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"mailEnabled\":false}"))) {
            mockMvc.perform(request.with(csrf()).cookie(session(OP1)))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("OPERATOR_NOT_ALLOWED"));
        }
    }
}
