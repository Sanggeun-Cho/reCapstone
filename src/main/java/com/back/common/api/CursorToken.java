package com.back.common.api;

import com.back.common.error.BusinessException;
import com.back.common.error.ErrorCode;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.time.DateTimeException;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.HashSet;
import java.util.Set;
import org.jspecify.annotations.Nullable;
import tools.jackson.core.JacksonException;
import tools.jackson.core.StreamReadFeature;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/**
 * 정렬을 고를 수 있는 커서 목록의 불투명 문자열 커서 (DESIGN_REVIEW 6.16).
 *
 * <p>JSON {@code {"v":1,"s":정렬,"id":마지막 항목 id, 정렬 키}}를 패딩 없는 base64url로 감싼다. 정렬 키는 정렬마다 하나로
 * 정해져 있다: id 순이면 없음, 이름 순이면 {@code name}, 기한 순이면 {@code exp}(인계가 없으면 null). 화면은 해석하지 않고
 * 받은 값을 그대로 돌려준다. 본인 목록 안의 위치만 정하므로 서명하지 않는다.
 *
 * <p>읽을 때는 형식을 엄격히 검사하고, 틀리면 400 {@code INVALID_INPUT}이다. 느슨하면 DB까지 간 값이 500이 된다.
 */
public record CursorToken(String sort, Key key, long id, @Nullable String name, @Nullable Instant exp) {

    /** 커서 문자열의 최대 길이 */
    public static final int MAX_LENGTH = 512;

    /** 이름 키의 최대 길이. 스페이스·그룹 이름 한도와 같다 */
    public static final int NAME_MAX = 50;

    private static final int VERSION = 1;

    private static final JsonMapper MAPPER = JsonMapper.builder()
            .enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
            .build();

    /** 정렬이 다음 페이지 위치를 정하는 데 id 말고 더 쓰는 키 */
    public enum Key {
        /** id만 쓴다 */
        ID,
        /** 이름 */
        NAME,
        /** 진행 중 인계의 기한. 인계가 없으면 null */
        EXP
    }

    /** 이 정렬을 가진 화면 정렬 선택지. 커서 형식은 정렬마다 정해진다 */
    public interface Sort {

        String name();

        Key cursorKey();
    }

    /** 마지막 항목의 위치. 정렬이 쓰지 않는 키는 버린다. */
    public static CursorToken of(Sort sort, long id, @Nullable String name, @Nullable Instant exp) {
        Key key = sort.cursorKey();
        return new CursorToken(sort.name(), key, id, key == Key.NAME ? name : null, key == Key.EXP ? exp : null);
    }

    /** 커서 문자열로 만든다. */
    public String encode() {
        ObjectNode node = MAPPER.createObjectNode();
        node.put("v", VERSION);
        node.put("s", sort);
        node.put("id", id);
        switch (key) {
            case ID -> {
            }
            case NAME -> node.put("name", name);
            case EXP -> {
                if (exp == null) {
                    node.putNull("exp");
                } else {
                    node.put("exp", exp.toString());
                }
            }
        }
        return Base64.getUrlEncoder().withoutPadding()
                .encodeToString(MAPPER.writeValueAsString(node).getBytes(StandardCharsets.UTF_8));
    }

    /**
     * 요청의 커서를 읽는다. 없거나 빈 값이면 첫 페이지라 null이다.
     *
     * @throws BusinessException 형식이 틀리거나 다른 정렬의 커서면 {@code INVALID_INPUT}
     */
    public static @Nullable CursorToken decode(@Nullable String raw, Sort sort) {
        if (raw == null || raw.isEmpty()) {
            return null;
        }
        if (raw.length() > MAX_LENGTH || raw.indexOf('=') >= 0) {
            throw invalid();
        }
        JsonNode node = parse(raw);
        Key key = sort.cursorKey();
        if (!node.isObject() || !keysOf(node).equals(expectedKeys(key))) {
            throw invalid();
        }
        JsonNode version = node.get("v");
        JsonNode sortNode = node.get("s");
        JsonNode idNode = node.get("id");
        if (!version.isIntegralNumber() || !version.canConvertToInt() || version.intValue() != VERSION
                || !sortNode.isString() || !sortNode.stringValue().equals(sort.name())
                || !idNode.isIntegralNumber() || !idNode.canConvertToLong()) {
            throw invalid();
        }
        long id = idNode.longValue();
        return switch (key) {
            case ID -> new CursorToken(sort.name(), key, id, null, null);
            case NAME -> new CursorToken(sort.name(), key, id, name(node.get("name")), null);
            case EXP -> new CursorToken(sort.name(), key, id, null, exp(node.get("exp")));
        };
    }

    private static JsonNode parse(String raw) {
        try {
            byte[] bytes = Base64.getUrlDecoder().decode(raw);
            String json = StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(bytes))
                    .toString();
            return MAPPER.readTree(json);
        } catch (IllegalArgumentException | CharacterCodingException | JacksonException e) {
            throw invalid();
        }
    }

    private static Set<String> keysOf(JsonNode node) {
        Set<String> keys = new HashSet<>();
        node.propertyNames().forEach(keys::add);
        return keys;
    }

    private static Set<String> expectedKeys(Key key) {
        return switch (key) {
            case ID -> Set.of("v", "s", "id");
            case NAME -> Set.of("v", "s", "id", "name");
            case EXP -> Set.of("v", "s", "id", "exp");
        };
    }

    private static String name(JsonNode node) {
        if (!node.isString()) {
            throw invalid();
        }
        String name = node.stringValue();
        if (name.isEmpty() || name.codePointCount(0, name.length()) > NAME_MAX
                || name.chars().anyMatch(c -> c <= 0x1F || c == 0x7F)) {
            throw invalid();
        }
        return name;
    }

    private static @Nullable Instant exp(JsonNode node) {
        if (node.isNull()) {
            return null;
        }
        if (!node.isString() || !node.stringValue().endsWith("Z")) {
            throw invalid();
        }
        try {
            Instant exp = Instant.parse(node.stringValue());
            int year = exp.atOffset(ZoneOffset.UTC).getYear();
            if (year < 1 || year > 9999) {
                throw invalid();
            }
            return exp;
        } catch (DateTimeException e) {
            throw invalid();
        }
    }

    private static BusinessException invalid() {
        return new BusinessException(ErrorCode.INVALID_INPUT);
    }
}
