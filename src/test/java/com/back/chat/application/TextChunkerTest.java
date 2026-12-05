package com.back.chat.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.back.chat.application.TextChunker.Chunk;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * KNW-17: 텍스트 조각 나누기 (정책 6.2 제4항). 조각은 상한 이하, 겹침 크기 일정, 원문 글자가 빠지지 않는다.
 * 토큰 근삿값은 한글 한 글자를 1토큰으로 센다(구현이 정한 방법, PR에 적는다). 그래서 예시는 한글로 쓴다.
 */
class TextChunkerTest {

    private static final int MAX = 10;
    private static final int OVERLAP = 2;

    private final TextChunker chunker = new TextChunker(MAX, OVERLAP);

    @Test
    @DisplayName("KNW-17: 한글은 한 글자를 1토큰으로 센다")
    void hangulTokenEstimate() {
        assertThat(TextChunker.estimateTokens("가나다")).isEqualTo(3);
        assertThat(TextChunker.estimateTokens("")).isZero();
    }

    @Test
    @DisplayName("KNW-17: 빈 텍스트는 조각 0개")
    void empty() {
        assertThat(chunker.split("")).isEmpty();
        assertThat(chunker.split("  \n\n ")).isEmpty();
    }

    @Test
    @DisplayName("KNW-17: 상한 이하 텍스트는 조각 1개이고 원문 그대로다")
    void underLimit() {
        List<Chunk> chunks = chunker.split("가나다라마바사아자차");

        assertThat(chunks).hasSize(1);
        assertThat(chunks.getFirst().text()).isEqualTo("가나다라마바사아자차");
        assertThat(chunks.getFirst().overlap()).isZero();
    }

    @Test
    @DisplayName("KNW-17: 문단이 여러 개면 문단 경계에서 나뉜다")
    void paragraphs() {
        String text = "가나다라마바\n\n사아자차카타\n\n파하거너더러";

        List<Chunk> chunks = chunker.split(text);

        assertThat(chunks).hasSize(3);
        assertThat(chunks.stream().map(chunk -> chunk.text().substring(chunk.overlap()).strip()))
                .containsExactly("가나다라마바", "사아자차카타", "파하거너더러");
        assertInvariants(text, chunks);
    }

    @Test
    @DisplayName("KNW-17: 상한보다 긴 한 문장은 글자 단위로 나뉜다")
    void longSentence() {
        StringBuilder sentence = new StringBuilder();
        for (int i = 0; i < 25; i++) {
            sentence.append((char) ('가' + i * 28));
        }
        String text = sentence.toString();

        List<Chunk> chunks = chunker.split(text);

        assertThat(chunks).hasSizeGreaterThan(2);
        assertInvariants(text, chunks);
    }

    @Test
    @DisplayName("KNW-17: 문장 경계가 있으면 문장 단위로 나뉜다")
    void sentences() {
        String text = "가나다라마. 바사아자차. 카타파하거.";

        List<Chunk> chunks = chunker.split(text);

        assertThat(chunks).hasSizeGreaterThan(1);
        assertThat(chunks.getFirst().text().strip()).endsWith(".");
        assertInvariants(text, chunks);
    }

    /** 모든 조각이 상한 이하, 겹침이 일정(앞 조각의 끝 OVERLAP토큰), 겹침을 빼고 이으면 원문 */
    private static void assertInvariants(String text, List<Chunk> chunks) {
        StringBuilder rebuilt = new StringBuilder();
        for (int i = 0; i < chunks.size(); i++) {
            Chunk chunk = chunks.get(i);
            assertThat(TextChunker.estimateTokens(chunk.text())).as("조각 %d 크기", i).isLessThanOrEqualTo(MAX);
            if (i == 0) {
                assertThat(chunk.overlap()).isZero();
            } else {
                String previous = chunks.get(i - 1).text();
                String overlap = chunk.text().substring(0, chunk.overlap());
                assertThat(previous).as("조각 %d의 겹침은 앞 조각의 끝", i).endsWith(overlap);
                assertThat(TextChunker.estimateTokens(overlap)).as("조각 %d의 겹침 크기", i).isEqualTo(OVERLAP);
            }
            rebuilt.append(chunk.text().substring(chunk.overlap()));
        }
        assertThat(rebuilt.toString()).as("원문 글자가 빠지지 않는다").isEqualTo(text);
    }
}
