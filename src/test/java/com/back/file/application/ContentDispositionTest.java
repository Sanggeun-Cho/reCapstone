package com.back.file.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.back.file.api.FileDto.Disposition;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * FILE-43: 내려받기 주소의 {@code Content-Disposition} (RFC 6266). {@code filename*}(UTF-8)과 함께
 * {@code filename=}에 ASCII 대체값을 넣는다. 대체값은 구형 클라이언트용이라 ASCII가 아닌 문자, 따옴표, 역슬래시,
 * 제어 문자를 {@code _}로 바꾼다. 한글은 {@code filename*}가 전한다.
 */
class ContentDispositionTest {

    @Test
    @DisplayName("FILE-43: ASCII 이름은 filename=과 filename*가 같다")
    void asciiName() {
        assertThat(FileServiceImpl.contentDisposition(Disposition.ATTACHMENT, "a.docx"))
                .isEqualTo("attachment; filename=\"a.docx\"; filename*=UTF-8''a.docx");
        assertThat(FileServiceImpl.contentDisposition(Disposition.INLINE, "a.png"))
                .isEqualTo("inline; filename=\"a.png\"; filename*=UTF-8''a.png");
    }

    @Test
    @DisplayName("FILE-43b: 한글은 대체값에서 글자 수만큼 _가 되고 filename*는 UTF-8 퍼센트 인코딩이다. 공백과 확장자는 남는다")
    void koreanName() {
        assertThat(FileServiceImpl.contentDisposition(Disposition.ATTACHMENT, "인수인계 자료.pdf"))
                .isEqualTo("attachment; filename=\"____ __.pdf\"; "
                        + "filename*=UTF-8''%EC%9D%B8%EC%88%98%EC%9D%B8%EA%B3%84%20%EC%9E%90%EB%A3%8C.pdf");
    }

    @Test
    @DisplayName("FILE-43c: 따옴표·역슬래시·제어 문자는 대체값에서 _가 되어 헤더 값을 깨뜨리지 못한다")
    void specialCharacters() {
        assertThat(FileServiceImpl.contentDisposition(Disposition.ATTACHMENT, "a\"b\\c\td.txt"))
                .isEqualTo("attachment; filename=\"a_b_c_d.txt\"; filename*=UTF-8''a%22b%5Cc%09d.txt");
    }
}
