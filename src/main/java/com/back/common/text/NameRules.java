package com.back.common.text;

import java.util.regex.Pattern;

/**
 * 그룹·스페이스 이름 규칙 (정책 2.1 제1항, 3.1, DESIGN_REVIEW 6.20).
 * <p>앞뒤에서 지우는 문자는 프론트엔드의 JS {@code String.prototype.trim()}과 같다(ECMAScript WhiteSpace + LineTerminator).
 * Java {@code strip()}과 다르다: {@code strip()}은 U+001C~U+001F를 지우지만 {@code trim()}은 지우지 않고, NBSP·U+202F·U+FEFF는
 * {@code trim()}만 지운다. 검증({@link #PATTERN})과 정리({@link #trim})가 같은 집합({@link #TRIMMED_CHARS})에서 나오므로
 * 기준이 갈리지 않는다.
 */
public final class NameRules {

    /** 정규식 문자 클래스 안에 넣는 지우는 문자 집합: U+0009~U+000D, U+0020, U+00A0, U+1680, U+2000~U+200A, U+2028, U+2029, U+202F, U+205F, U+3000, U+FEFF */
    private static final String TRIMMED_CHARS =
            "\\t\\n\\x0B\\f\\r \\u00A0\\u1680\\u2000-\\u200A\\u2028\\u2029\\u202F\\u205F\\u3000\\uFEFF";
    private static final String CONTROL_CHARS = "\\x00-\\x1F\\x7F";
    /** NEL(U+0085)은 지우지 않지만 앞뒤에 오면 받지 않는다(기존 동작). */
    private static final String NEL = "\\u0085";

    private static final String EDGE = "[^" + TRIMMED_CHARS + CONTROL_CHARS + NEL + "]";
    private static final String INNER = "[^" + CONTROL_CHARS + "]";
    private static final String TRIMMED = "[" + TRIMMED_CHARS + "]";

    /** 지운 뒤 1~50자이고 안쪽에 제어 문자(U+0000~U+001F, U+007F)가 없는 이름. 앞뒤로는 지우는 문자만 더 받는다. */
    public static final String PATTERN = TRIMMED + "*" + EDGE + "(?:" + INNER + "{0,48}" + EDGE + ")?" + TRIMMED + "*";
    public static final String MESSAGE = "앞뒤 공백을 뺀 1~50자이고 줄바꿈·탭 같은 제어 문자가 없어야 합니다.";

    private static final Pattern TRIMMED_CHAR = Pattern.compile(TRIMMED);

    private NameRules() {
    }

    /** 이름 앞뒤에서 {@link #TRIMMED_CHARS}를 지운다. */
    public static String trim(String name) {
        int start = 0;
        int end = name.length();
        while (start < end && isTrimmed(name.charAt(start))) {
            start++;
        }
        while (end > start && isTrimmed(name.charAt(end - 1))) {
            end--;
        }
        return name.substring(start, end);
    }

    private static boolean isTrimmed(char c) {
        return TRIMMED_CHAR.matcher(String.valueOf(c)).matches();
    }
}
