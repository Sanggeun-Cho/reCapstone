package com.back.chat;

import static org.assertj.core.api.Assertions.assertThat;

import com.back.support.ChatTestSupport;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 맥락 (정책 6.1 제5항, 6.3 제2항). 같은 스페이스에서 본인의 최근 대화 5개만, 리셋된 기록은 빼고, 오래된 것부터 넣는다.
 */
class ChatContextTest extends ChatTestSupport {

    @BeforeEach
    void material() throws Exception {
        // 자료가 있어야 모델을 부르고 프롬프트가 남는다 (CHAT-06)
        uploadAndEmbed("guide.txt", "정산 안내 자료");
    }

    @Test
    @DisplayName("CTX-01: bob의 S 기록 7건이 있으면 프롬프트에 최근 5건만 오래된 것부터 들어간다")
    void recentFiveOldestFirst() throws Exception {
        Instant base = clock.instant().minus(Duration.ofHours(1));
        for (int i = 1; i <= 7; i++) {
            insertMessage(s, bob, "지난질문" + i, "지난답변" + i, base.plusSeconds(i), null);
        }

        askOk("새 질문");

        String prompt = chatModel.lastAll();
        assertThat(prompt).doesNotContain("지난질문1", "지난질문2", "지난답변1", "지난답변2");
        List<Integer> positions = new ArrayList<>();
        for (int i = 3; i <= 7; i++) {
            assertThat(prompt).contains("지난질문" + i, "지난답변" + i);
            positions.add(prompt.indexOf("지난질문" + i));
        }
        assertThat(positions).as("오래된 것부터").isSorted();
        assertThat(prompt.lastIndexOf("새 질문")).as("새 질문은 맥락 뒤").isGreaterThan(positions.getLast());
    }

    @Test
    @DisplayName("CTX-02: 다른 스페이스의 기록과 다른 사람(과거 담당 alice)의 기록은 맥락에 들어가지 않는다")
    void otherSpaceAndOtherUserExcluded() throws Exception {
        long other = otherSpaceOfBob();
        insertMessage(other, bob, "다른스페이스질문", "다른스페이스답변");
        insertMessage(s, alice, "앨리스질문", "앨리스답변");
        insertMessage(s, bob, "내질문", "내답변");

        askOk("새 질문");

        assertThat(chatModel.lastAll()).contains("내질문", "내답변")
                .doesNotContain("다른스페이스질문", "다른스페이스답변", "앨리스질문", "앨리스답변");
    }

    @Test
    @DisplayName("CTX-03: 리셋된 bob의 기록 3건과 리셋 뒤 1건이 있으면, 다시 담당자가 된 bob의 맥락에는 리셋 뒤 1건만")
    void resetHistoryExcluded() throws Exception {
        Instant base = clock.instant().minus(Duration.ofDays(2));
        Instant resetAt = base.plus(Duration.ofDays(1));
        for (int i = 1; i <= 3; i++) {
            insertMessage(s, bob, "리셋된질문" + i, "리셋된답변" + i, base.plusSeconds(i), resetAt);
        }
        insertMessage(s, bob, "리셋뒤질문", "리셋뒤답변", resetAt.plusSeconds(60), null);

        askOk("새 질문");

        assertThat(chatModel.lastAll()).contains("리셋뒤질문", "리셋뒤답변")
                .doesNotContain("리셋된질문", "리셋된답변");
    }
}
