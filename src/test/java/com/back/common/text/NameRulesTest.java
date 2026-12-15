package com.back.common.text;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

class NameRulesTest {

    /** JS {@code String.prototype.trim()}이 지우는 문자: ECMAScript WhiteSpace + LineTerminator */
    static Stream<Integer> trimmedCharacters() {
        return Stream.of(
                IntStream.rangeClosed(0x0009, 0x000D).boxed(),
                Stream.of(0x0020, 0x00A0, 0x1680),
                IntStream.rangeClosed(0x2000, 0x200A).boxed(),
                Stream.of(0x2028, 0x2029, 0x202F, 0x205F, 0x3000, 0xFEFF))
                .flatMap(s -> s);
    }

    @ParameterizedTest
    @MethodSource("trimmedCharacters")
    @DisplayName("GRP-02h: JS trim()이 지우는 문자는 앞뒤에 붙으면 모두 지워진다")
    void trimsEveryCharacterOfTheJsTrimSet(int codePoint) {
        // 근거: 정책 2.1 제1항, DESIGN_REVIEW 6.20
        // given
        String c = new String(Character.toChars(codePoint));

        // when
        String result = NameRules.trim(c + c + "팀A" + c + c);

        // then
        assertThat(result).as("U+%04X", codePoint).isEqualTo("팀A");
    }

    @ParameterizedTest
    @MethodSource("notTrimmedCharacters")
    @DisplayName("GRP-02h: NEL(U+0085)·U+200B·U+001C~U+001F는 JS trim()이 지우지 않으므로 지우지 않는다")
    void keepsCharactersTheJsTrimKeeps(int codePoint) {
        // 근거: 정책 2.1 제1항, DESIGN_REVIEW 6.20
        // given
        String c = new String(Character.toChars(codePoint));
        String name = c + "팀A" + c;

        // when
        String result = NameRules.trim(name);

        // then
        assertThat(result).as("U+%04X", codePoint).isEqualTo(name);
    }

    static Stream<Integer> notTrimmedCharacters() {
        // U+001C~U+001F: Java strip()은 지우지만 JS trim()은 지우지 않는다
        return Stream.of(0x0085, 0x200B, 0x001C, 0x001D, 0x001E, 0x001F);
    }
}
