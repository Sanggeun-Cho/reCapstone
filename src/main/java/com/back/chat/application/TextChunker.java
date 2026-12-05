package com.back.chat.application;

import java.util.List;

/**
 * 텍스트를 조각으로 나눈다 (정책 6.2 제4항: 길이와 관계없이 전체를 반영한다).
 * 문단 → 문장 → 글자 순으로 경계를 찾아 {@code maxTokens} 이하로 자르고, 앞 조각의 끝 {@code overlapTokens}만큼을
 * 다음 조각 앞에 붙인다. 원문 글자는 빠지지 않는다: 각 조각에서 겹친 앞부분을 뺀 나머지를 이으면 원문이다.
 * <p>
 * 토큰 수는 근삿값이다 ({@link #estimateTokens}).
 */
public class TextChunker {

    /**
     * 조각 하나.
     *
     * @param text 조각 내용. 앞 조각과 겹친 부분을 포함한다
     * @param overlap 앞 조각의 끝에서 가져온 글자 수. 첫 조각은 0
     */
    public record Chunk(String text, int overlap) {
    }

    private final int maxTokens;
    private final int overlapTokens;

    public TextChunker(int maxTokens, int overlapTokens) {
        if (overlapTokens < 0 || overlapTokens >= maxTokens) {
            throw new IllegalArgumentException("overlap must be in [0, maxTokens)");
        }
        this.maxTokens = maxTokens;
        this.overlapTokens = overlapTokens;
    }

    public List<Chunk> split(String text) {
        throw new UnsupportedOperationException("S6 구현 전");
    }

    /** 토큰 수 근삿값 */
    public static int estimateTokens(String text) {
        throw new UnsupportedOperationException("S6 구현 전");
    }
}
