package com.back.chat.application;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * 텍스트를 조각으로 나눈다 (정책 6.2 제4항: 길이와 관계없이 전체를 반영한다).
 * 문단 → 문장 → 글자 순으로 경계를 찾아 {@code maxTokens} 이하로 자르고, 앞 조각의 끝 {@code overlapTokens}만큼을
 * 다음 조각 앞에 붙인다. 원문 글자는 빠지지 않는다: 각 조각에서 겹친 앞부분을 뺀 나머지를 이으면 원문이다.
 * <p>
 * 토큰 수는 근삿값이다 ({@link #estimateTokens}).
 */
public class TextChunker {

    /** 빈 줄. 경계 앞에서 자르므로 빈 줄은 다음 문단에 붙는다 */
    private static final Pattern PARAGRAPH = Pattern.compile("(?=\n[ \t\r]*\n)");
    /** 문장 끝 부호 뒤의 공백, 또는 줄바꿈. 부호는 앞 문장에, 공백과 줄바꿈은 다음 문장에 붙는다 */
    private static final Pattern SENTENCE = Pattern.compile("(?<=[.!?。])(?=\s)|(?=\n)");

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
        int total = estimateTokens(text);
        if (total == 0) {
            return List.of();
        }
        if (total <= maxTokens) {
            return List.of(new Chunk(text, 0));
        }
        // 어느 단위든 겹침을 붙인 새 조각에 들어가도록 겹침만큼 작게 쪼갠다
        List<String> units = new ArrayList<>();
        atomize(text, 0, maxTokens - overlapTokens, units);
        return pack(units);
    }

    /**
     * 토큰 수 근삿값: 공백이 아닌 글자 하나를 1토큰으로 센다. 한글은 실제 토크나이저와 비슷하고, 영문과 숫자는 실제보다
     * 크게 세므로 조각이 상한을 넘지 않는 쪽이다.
     */
    public static int estimateTokens(String text) {
        int count = 0;
        for (int i = 0; i < text.length(); ) {
            int codePoint = text.codePointAt(i);
            if (!Character.isWhitespace(codePoint)) {
                count++;
            }
            i += Character.charCount(codePoint);
        }
        return count;
    }

    /** 단위들을 앞에서부터 담다가 상한을 넘기 전에 조각을 닫는다. 다음 조각은 앞 조각의 끝으로 시작한다 */
    private List<Chunk> pack(List<String> units) {
        List<Chunk> chunks = new ArrayList<>();
        StringBuilder body = new StringBuilder();
        int bodyTokens = 0;
        String overlap = "";
        int overlapCount = 0;
        for (String unit : units) {
            int tokens = estimateTokens(unit);
            if (bodyTokens > 0 && overlapCount + bodyTokens + tokens > maxTokens) {
                String text = overlap + body;
                chunks.add(new Chunk(text, overlap.length()));
                overlap = tail(text, overlapTokens);
                overlapCount = estimateTokens(overlap);
                body.setLength(0);
                bodyTokens = 0;
            }
            body.append(unit);
            bodyTokens += tokens;
        }
        chunks.add(new Chunk(overlap + body, overlap.length()));
        return chunks;
    }

    /** 단위마다 {@code budget} 토큰 이하가 되도록 문단 → 문장 → 글자 순으로 쪼갠다 */
    private static void atomize(String text, int level, int budget, List<String> out) {
        if (estimateTokens(text) <= budget) {
            out.add(text);
            return;
        }
        if (level == 2) {
            byCharacters(text, budget, out);
            return;
        }
        List<String> parts = splitKeeping(text, level == 0 ? PARAGRAPH : SENTENCE);
        if (parts.size() == 1) {
            atomize(text, level + 1, budget, out);
            return;
        }
        for (String part : parts) {
            atomize(part, level + 1, budget, out);
        }
    }

    /** 경계에서 자른다. 경계는 폭이 없어 이으면 원문이다 */
    private static List<String> splitKeeping(String text, Pattern boundary) {
        List<String> parts = new ArrayList<>();
        for (String part : boundary.split(text, -1)) {
            if (!part.isEmpty()) {
                parts.add(part);
            }
        }
        return parts;
    }

    /** 경계가 없는 긴 문장. 토큰 {@code budget}개마다 자르고, 공백은 앞 조각에 둔다 */
    private static void byCharacters(String text, int budget, List<String> out) {
        StringBuilder piece = new StringBuilder();
        int tokens = 0;
        for (int i = 0; i < text.length(); ) {
            int codePoint = text.codePointAt(i);
            boolean token = !Character.isWhitespace(codePoint);
            if (token && tokens == budget) {
                out.add(piece.toString());
                piece.setLength(0);
                tokens = 0;
            }
            piece.appendCodePoint(codePoint);
            if (token) {
                tokens++;
            }
            i += Character.charCount(codePoint);
        }
        if (!piece.isEmpty()) {
            out.add(piece.toString());
        }
    }

    /** 끝에서부터 토큰 {@code tokens}개가 되는 가장 짧은 꼬리. 토큰 글자로 시작한다 */
    private static String tail(String text, int tokens) {
        if (tokens == 0) {
            return "";
        }
        int count = 0;
        for (int i = text.length(); i > 0; ) {
            int codePoint = text.codePointBefore(i);
            i -= Character.charCount(codePoint);
            if (!Character.isWhitespace(codePoint) && ++count == tokens) {
                return text.substring(i);
            }
        }
        return text;
    }
}
