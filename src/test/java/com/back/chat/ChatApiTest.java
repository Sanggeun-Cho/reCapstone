package com.back.chat;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.back.support.ChatTestSupport;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * 질문 API의 입력 검증과 권한 (정책 6.1 제1항, 4.2 제3항).
 */
class ChatApiTest extends ChatTestSupport {

    @Test
    @DisplayName("CHAT-02: question이 없거나 공백이거나 2001자면 400 INVALID_INPUT, 2000자는 성공")
    void questionValidation() throws Exception {
        post(messages(s), BOB, "{}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
        ask(BOB, s, "   ").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
        ask(BOB, s, "가".repeat(2001)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT"));

        ask(BOB, s, "가".repeat(2000)).andExpect(status().isCreated());
        assertThat(messagesOf(s, bob)).isOne();
    }

    @ParameterizedTest(name = "{0} → {1}")
    @CsvSource({"anon, 401", "mallory, 404", "dave, 404", "carol, 403", "alice, 403", "bob, 201"})
    @DisplayName("CHAT-04: 담당자만 질문한다. anon 401 / mallory·dave 404 / carol(인계 중 인수자)·alice 403 / bob 201")
    void onlyAssigneeAsks(String user, int expected) throws Exception {
        handoverStatus.start(s, g, bob, carol);

        int actual = ask(email(user), s, "정산은 언제 해?").andReturn().getResponse().getStatus();

        assertThat(actual).isEqualTo(expected);
        assertThat(messagesOfSpace(s)).isEqualTo(expected == 201 ? 1 : 0);
    }

    static String email(String user) {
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
