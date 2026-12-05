package com.back.chat;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.back.chat.application.ChatModelException;
import com.back.support.ChatTestSupport;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 대화 기록 조회(커서, 무한 스크롤)와 모델 오류 응답 (정책 6.3 제1항, 6.5).
 */
class ChatHistoryApiTest extends ChatTestSupport {

    @Test
    @DisplayName("HIST-01: 기록 10건에서 size=4(커서 없음)면 최근 4건을 오래된 → 최신 순서로, nextCursor 있음")
    void firstPage() throws Exception {
        tenMessages();

        String body = historyBody(BOB, s, "size=4");

        assertThat((List<String>) read(body, "$.items[*].question")).containsExactly("질문7", "질문8", "질문9", "질문10");
        assertThat((Object) read(body, "$.nextCursor")).isNotNull();
    }

    @Test
    @DisplayName("HIST-02: nextCursor로 다음 페이지를 부르면 그 이전 4건")
    void nextPage() throws Exception {
        tenMessages();
        Number cursor = read(historyBody(BOB, s, "size=4"), "$.nextCursor");

        String body = historyBody(BOB, s, "size=4&cursor=" + cursor);

        assertThat((List<String>) read(body, "$.items[*].question")).containsExactly("질문3", "질문4", "질문5", "질문6");
    }

    @Test
    @DisplayName("HIST-03: bob과 alice(과거 담당)의 S 기록이 있으면 bob은 본인 기록만 본다")
    void ownHistoryOnly() throws Exception {
        insertMessage(s, alice, "앨리스질문", "앨리스답변");
        insertMessage(s, bob, "밥질문", "밥답변");

        String body = historyBody(BOB, s, null);

        assertThat((List<String>) read(body, "$.items[*].question")).containsExactly("밥질문");
    }

    @Test
    @DisplayName("HIST-04: 모델 503이면 503 CHAT_MODEL_UNAVAILABLE, 기록 0행")
    void modelUnavailable() throws Exception {
        uploadAndEmbed("guide.txt", "정산 안내");
        chatModel.fail(ChatModelException.unavailable());

        ask(BOB, s, "정산 안내").andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("CHAT_MODEL_UNAVAILABLE"))
                .andExpect(jsonPath("$.detail").value("챗봇이 지금 응답할 수 없습니다. 잠시 뒤 다시 질문해 주세요."));

        assertThat(messagesOfSpace(s)).isZero();
    }

    @Test
    @DisplayName("HIST-04: 모델 시간 초과면 504 CHAT_MODEL_TIMEOUT, 기록 0행")
    void modelTimeout() throws Exception {
        uploadAndEmbed("guide.txt", "정산 안내");
        chatModel.fail(ChatModelException.timeout());

        ask(BOB, s, "정산 안내").andExpect(status().isGatewayTimeout())
                .andExpect(jsonPath("$.code").value("CHAT_MODEL_TIMEOUT"));

        assertThat(messagesOfSpace(s)).isZero();
    }

    @Test
    @DisplayName("HIST-04: 상위 429면 429 CHAT_RATE_LIMITED와 Retry-After를 그대로 전달하고, 기록 0행")
    void rateLimited() throws Exception {
        uploadAndEmbed("guide.txt", "정산 안내");
        chatModel.fail(ChatModelException.rateLimited(Duration.ofSeconds(30)));

        ask(BOB, s, "정산 안내").andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("CHAT_RATE_LIMITED"))
                .andExpect(header().string("Retry-After", "30"))
                .andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.containsString("약 30초 뒤")));

        assertThat(messagesOfSpace(s)).isZero();
    }

    @Test
    @DisplayName("HIST-04: 상위 429에 Retry-After가 없으면 헤더 없이 \"잠시 뒤\"로 안내한다")
    void rateLimitedWithoutRetryAfter() throws Exception {
        uploadAndEmbed("guide.txt", "정산 안내");
        chatModel.fail(ChatModelException.rateLimited(null));

        ask(BOB, s, "정산 안내").andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("CHAT_RATE_LIMITED"))
                .andExpect(header().doesNotExist("Retry-After"))
                .andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.containsString("잠시 뒤")));

        assertThat(messagesOfSpace(s)).isZero();
    }

    private void tenMessages() {
        Instant base = clock.instant().minus(Duration.ofHours(1));
        for (int i = 1; i <= 10; i++) {
            insertMessage(s, bob, "질문" + i, "답변" + i, base.plusSeconds(i), null);
        }
    }
}
