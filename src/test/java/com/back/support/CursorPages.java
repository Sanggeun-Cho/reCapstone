package com.back.support;

import static org.assertj.core.api.Assertions.assertThat;

import com.jayway.jsonpath.JsonPath;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;

/**
 * 불투명 문자열 커서 목록(DESIGN_REVIEW 6.16) 테스트 도우미. 커서를 직접 만들고, 응답의 {@code nextCursor}를 따라 끝까지 읽는다.
 */
public final class CursorPages {

    /** 공통 오류 문구 ({@code ErrorCode.INVALID_INPUT}) */
    public static final String INVALID_INPUT_DETAIL = "입력한 값이 올바르지 않습니다. 확인한 뒤 다시 시도해 주세요.";

    private CursorPages() {
    }

    /** JSON을 UTF-8 base64url(패딩 없음)로 감싼 커서 */
    public static String token(String json) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(json.getBytes(StandardCharsets.UTF_8));
    }

    /** 한 페이지를 읽는다. {@code cursor}가 null이면 첫 페이지 */
    @FunctionalInterface
    public interface PageReader {
        String read(String cursor) throws Exception;
    }

    /**
     * {@code nextCursor}를 따라 끝까지 읽어 {@code itemPath}의 값을 페이지별로 모은다. 중간 {@code nextCursor}는 문자열이어야 하고,
     * 마지막 페이지의 {@code nextCursor}는 null이어야 한다.
     */
    public static <T> List<List<T>> walk(PageReader reader, String itemPath) throws Exception {
        List<List<T>> pages = new ArrayList<>();
        String cursor = null;
        for (int i = 0; i < 50; i++) {
            String body = reader.read(cursor);
            pages.add(new ArrayList<>(JsonPath.<List<T>>read(body, itemPath)));
            Object next = JsonPath.read(body, "$.nextCursor");
            if (next == null) {
                return pages;
            }
            assertThat(next).as("nextCursor는 불투명 문자열").isInstanceOf(String.class);
            cursor = (String) next;
        }
        throw new AssertionError("50페이지를 넘게 이어짐");
    }

    /** 페이지를 이어 붙인다. */
    public static <T> List<T> flatten(List<List<T>> pages) {
        return pages.stream().flatMap(List::stream).toList();
    }
}
